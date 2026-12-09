package com.gucardev.excelcsvimport.importing;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.CellType;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.springframework.stereotype.Component;

/**
 * Turns an uploaded {@code .xlsx} (first sheet) or {@code .csv} into a {@link RowSource}: the header row and the
 * non-blank rows as trimmed text. Nothing is typed here; limits are enforced while reading, so an oversized file
 * stops early.
 */
@Component
public class ImportFileReader {

    static final String NOT_UTF8_HINT = "The file is not UTF-8. In Excel use \"Save as\" > \"CSV UTF-8 (Comma "
            + "delimited)\": plain \"CSV\" is written in the Windows code page (Windows-1254 for Turkish), and "
            + "letters such as ş and ğ would arrive corrupted.";

    private final ImportProperties limits;

    public ImportFileReader(ImportProperties limits) {
        this.limits = limits;
    }

    public RowSource read(String filename, byte[] bytes) {
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        if (name.endsWith(".xlsx")) {
            return xlsx(bytes);
        }
        if (name.endsWith(".csv")) {
            return csv(bytes);
        }
        throw new ImportException(ImportErrorCode.UNSUPPORTED_FILE, "Only .xlsx and .csv files can be imported");
    }

    // ------------------------------------------------------------------------------------------------ xlsx

    private RowSource xlsx(byte[] bytes) {
        long max = limits.maxUnzipped().toBytes();
        if (inflatedSize(bytes, max) > max) {
            throw new ImportException(ImportErrorCode.UNZIPPED_TOO_LARGE, "The workbook unpacks to more than "
                    + limits.maxUnzipped().toMegabytes() + " MB");
        }
        checkCellGrid(bytes, 10L * limits.maxRows() * limits.maxColumns());
        Collector rows = new Collector();
        try (ReadableWorkbook workbook = new ReadableWorkbook(new ByteArrayInputStream(bytes));
             Stream<Row> sheet = workbook.getFirstSheet().openStream()) {
            Iterator<Row> it = sheet.iterator();
            while (it.hasNext()) {
                Row row = it.next();
                List<String> cells = new ArrayList<>();
                Set<Integer> numeric = new HashSet<>();
                Set<Integer> formulas = new HashSet<>();
                for (int i = 0; i < row.getCellCount(); i++) {
                    Cell cell = row.getCell(i);
                    cells.add(text(cell));
                    if (cell != null && cell.getType() == CellType.NUMBER) {
                        numeric.add(i);
                    }
                    if (cell != null && cell.getType() == CellType.FORMULA
                            && (cell.getRawValue() == null || cell.getRawValue().isBlank())) {
                        formulas.add(i);
                    }
                }
                rows.accept(row.getRowNum(), cells, numeric, formulas);
            }
        } catch (ImportException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // not a workbook after all: a renamed file, a zip of something else, a damaged file
            throw new ImportException(ImportErrorCode.UNSUPPORTED_FILE, "The file is not a readable .xlsx workbook");
        }
        return rows.finish();
    }

    /**
     * Inflates every entry once, counting the bytes actually produced - not the sizes the archive claims, which a
     * zip bomb lies about - and stops as soon as the count passes {@code max}. Returns the count (at most
     * {@code max + 1} when it stopped). Uses commons-compress {@code ZipFile}, which reads the central directory:
     * {@code java.util.zip.ZipInputStream} refuses STORED entries written with a data descriptor.
     */
    static long inflatedSize(byte[] bytes, long max) {
        long total = 0;
        byte[] buffer = new byte[64 * 1024];
        try (ZipFile zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()) {
            for (ZipArchiveEntry entry : Collections.list(zip.getEntries())) {
                try (InputStream in = zip.getInputStream(entry)) {
                    int n;
                    while ((n = in.read(buffer)) > 0) {
                        total += n;
                        if (total > max) {
                            return total;
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            throw new ImportException(ImportErrorCode.UNSUPPORTED_FILE, "The file is not a readable .xlsx workbook");
        }
        return total;
    }

    /** XFD: Excel's last column. */
    static final int LAST_COLUMN = 16_384;

    /**
     * The workbook reader pads every row with empty cells up to the column of its last cell, and allocates each
     * later row that wide too. So a few kilobytes can ask for billions of cells: one cell at column FPMZHIW, or
     * thousands of rows each with a styled cell in column XFD. This pass reads only the cell references of the
     * sheets - streaming, no DTDs - and refuses a column past XFD ({@code UNSUPPORTED_FILE}) or a grid of more
     * than {@code maxSlots} cells as the reader would allocate them ({@code TOO_MANY_CELLS}).
     */
    static void checkCellGrid(byte[] bytes, long maxSlots) {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        long slots = 0;
        try (ZipFile zip = ZipFile.builder().setSeekableByteChannel(new SeekableInMemoryByteChannel(bytes)).get()) {
            for (ZipArchiveEntry entry : Collections.list(zip.getEntries())) {
                String name = entry.getName();
                if (!name.startsWith("xl/worksheets/") || !name.endsWith(".xml")
                        || name.indexOf('/', "xl/worksheets/".length()) >= 0) {
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    XMLStreamReader xml = factory.createXMLStreamReader(in);
                    int width = 0;
                    int column = 0;
                    while (xml.hasNext()) {
                        int event = xml.next();
                        if (event == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("row")) {
                            column = 0;
                        } else if (event == XMLStreamConstants.START_ELEMENT && xml.getLocalName().equals("c")) {
                            String ref = xml.getAttributeValue(null, "r");
                            column = ref == null ? column + 1 : column(ref);
                            if (column > LAST_COLUMN) {
                                throw new ImportException(ImportErrorCode.UNSUPPORTED_FILE,
                                        "The workbook has a cell beyond Excel's last column (XFD)");
                            }
                            width = Math.max(width, column);
                        } else if (event == XMLStreamConstants.END_ELEMENT && xml.getLocalName().equals("row")) {
                            slots += width;
                            if (slots > maxSlots) {
                                throw ImportException.invalid("The sheet is too large", List.of(ImportError.ofFile(
                                        "TOO_MANY_CELLS", "The rows reach too far to the right: delete the unused "
                                                + "columns and rows (also empty but formatted ones) and try again")));
                            }
                        }
                    }
                    xml.close();
                }
            }
        } catch (IOException | XMLStreamException | RuntimeException e) {
            if (e instanceof ImportException importException) {
                throw importException;
            }
            throw new ImportException(ImportErrorCode.UNSUPPORTED_FILE, "The file is not a readable .xlsx workbook");
        }
    }

    /** The 1-based column of a reference such as {@code AB12}; past {@link #LAST_COLUMN} for 4+ letters. */
    private static int column(String ref) {
        int column = 0;
        int letters = 0;
        for (int i = 0; i < ref.length() && Character.isLetter(ref.charAt(i)); i++) {
            if (++letters > 3) {
                return LAST_COLUMN + 1;
            }
            column = column * 26 + Character.toUpperCase(ref.charAt(i)) - 'A' + 1;
        }
        return column;
    }

    /** Text of a cell, never evaluated: a formula gives its computed value stored in the file, if any. */
    private static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        String text = switch (cell.getType()) {
            case NUMBER -> plain(cell.asNumber());
            case BOOLEAN -> String.valueOf(cell.asBoolean());
            case EMPTY -> "";
            case FORMULA -> cell.getRawValue() == null ? "" : cell.getRawValue();
            default -> cell.getText() == null ? "" : cell.getText();
        };
        return text.strip();
    }

    /**
     * {@code 12.5} rather than {@code 1.25E+1}; but {@code 1E+999999999} stays as it is - written out it would be
     * a billion characters - and is refused as a number later.
     */
    private static String plain(BigDecimal number) {
        BigDecimal stripped = number.stripTrailingZeros();
        if (stripped.precision() - stripped.scale() > 20 || stripped.scale() > 20) {
            return stripped.toString();
        }
        return stripped.toPlainString();
    }

    // ------------------------------------------------------------------------------------------------- csv

    private RowSource csv(byte[] bytes) {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            throw new ImportException(ImportErrorCode.NOT_UTF8, NOT_UTF8_HINT);
        }
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        int[] newlines = newlines(text);
        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter(text))
                .setIgnoreEmptyLines(true)
                .get();
        Collector rows = new Collector();
        try (CSVParser parser = CSVParser.parse(text, format)) {
            for (CSVRecord record : parser) {
                List<String> cells = record.stream().map(String::strip).toList();
                rows.accept(lineOf(text, newlines, record.getCharacterPosition()), cells, Set.of(), Set.of());
            }
        } catch (IOException | UncheckedIOException | IllegalStateException e) {
            throw ImportException.invalid("The file is not valid CSV", List.of(ImportError.ofFile("MALFORMED_CSV",
                    "Not valid CSV (an unclosed quote?): " + e.getMessage())));
        }
        return rows.finish();
    }

    /** {@code ;} when the first non-blank line has more of them than commas (Excel in a Turkish locale). */
    private static char delimiter(String text) {
        String header = text.lines().filter(line -> !line.isBlank()).findFirst().orElse("");
        long semicolons = header.chars().filter(c -> c == ';').count();
        long commas = header.chars().filter(c -> c == ',').count();
        return semicolons > commas ? ';' : ',';
    }

    /** Where lines end: at LF, and at a CR not followed by LF (old Mac files end lines with CR alone). */
    private static int[] newlines(String text) {
        return java.util.stream.IntStream.range(0, text.length())
                .filter(i -> text.charAt(i) == '\n'
                        || text.charAt(i) == '\r' && (i + 1 == text.length() || text.charAt(i + 1) != '\n'))
                .toArray();
    }

    /**
     * 1-based line where a record starts: a quoted cell may span lines, so records are not lines. The parser's
     * position is where it started looking, before the empty lines it skipped.
     */
    private static int lineOf(String text, int[] newlines, long position) {
        int start = (int) position;
        while (start < text.length() && (text.charAt(start) == '\n' || text.charAt(start) == '\r')) {
            start++;
        }
        int index = Arrays.binarySearch(newlines, start);
        return (index >= 0 ? index : -index - 1) + 1;
    }

    // ---------------------------------------------------------------------------------------------- shared

    /** Header detection and the row, column and cell limits, the same for both formats. */
    private final class Collector {

        private List<String> headers;
        private final List<RowSource.Row> rows = new ArrayList<>();
        private int seen;

        /**
         * @param numeric  cell indexes holding workbook number cells
         * @param formulas cell indexes holding formulas without a computed value
         */
        void accept(int number, List<String> cells, Set<Integer> numeric, Set<Integer> formulas) {
            // blank rows are cheap to write; without a cap they would still be read one by one
            if (++seen > 10L * limits.maxRows()) {
                throw tooManyRows();
            }
            if (cells.stream().allMatch(String::isEmpty)) {
                return;
            }
            if (headers == null) {
                headers = headers(cells);
                return;
            }
            if (rows.size() >= limits.maxRows()) {
                throw tooManyRows();
            }
            Map<String, String> byHeader = new LinkedHashMap<>();
            Set<String> numericHeaders = new HashSet<>();
            Set<String> formulaHeaders = new HashSet<>();
            List<ImportError> problems = new ArrayList<>();
            for (int i = 0; i < headers.size(); i++) {
                String header = headers.get(i);
                String cell = i < cells.size() ? cells.get(i) : "";
                if (cell.length() > limits.maxCellLength()) {
                    problems.add(new ImportError(number, header, "TOO_LONG",
                            "At most " + limits.maxCellLength() + " characters"));
                }
                byHeader.put(header, cell);
                if (numeric.contains(i)) {
                    numericHeaders.add(header);
                }
                if (formulas.contains(i)) {
                    formulaHeaders.add(header);
                }
            }
            for (int i = headers.size(); i < cells.size(); i++) {
                if (!cells.get(i).isEmpty()) {
                    problems.add(new ImportError(number, "column " + (i + 1), "EXTRA_CELL",
                            "This cell has no header, so it would be ignored"));
                }
            }
            rows.add(new RowSource.Row(number, byHeader, numericHeaders, formulaHeaders, problems));
        }

        private List<String> headers(List<String> cells) {
            int last = cells.size();
            while (last > 0 && cells.get(last - 1).isEmpty()) {
                last--;
            }
            List<String> names = List.copyOf(cells.subList(0, last));
            if (names.size() > limits.maxColumns()) {
                throw ImportException.invalid("Too many columns", List.of(new ImportError(0, "header",
                        "TOO_MANY_COLUMNS", "At most " + limits.maxColumns() + " columns")));
            }
            List<ImportError> errors = new ArrayList<>();
            Set<String> seenNames = new HashSet<>();
            for (int i = 0; i < names.size(); i++) {
                String header = names.get(i);
                if (header.isEmpty()) {
                    errors.add(new ImportError(0, "column " + (i + 1), "EMPTY_HEADER", "This column has no name"));
                } else if (!seenNames.add(header.toLowerCase(Locale.ROOT))) {
                    errors.add(new ImportError(0, header, "DUPLICATE_HEADER", "This column appears more than once"));
                }
            }
            if (!errors.isEmpty()) {
                throw ImportException.invalid("The header row has errors", errors);
            }
            return names;
        }

        private ImportException tooManyRows() {
            return ImportException.invalid("Too many rows", List.of(ImportError.ofFile("TOO_MANY_ROWS",
                    "At most " + limits.maxRows() + " rows can be imported at once")));
        }

        RowSource finish() {
            if (headers == null) {
                throw ImportException.invalid("The file is empty",
                        List.of(ImportError.ofFile("EMPTY_FILE", "The file has no header row")));
            }
            return new RowSource(headers, List.copyOf(rows));
        }
    }
}
