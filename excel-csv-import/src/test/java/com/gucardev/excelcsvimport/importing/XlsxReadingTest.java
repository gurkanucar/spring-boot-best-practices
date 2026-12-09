package com.gucardev.excelcsvimport.importing;

import static com.gucardev.excelcsvimport.importing.Workbooks.xlsx;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class XlsxReadingTest {

    private final ImportFileReader reader = new ImportFileReader(
            new ImportProperties(100, 10, 100, DataSize.ofMegabytes(1), 200));

    private RowSource read(byte[] workbook) {
        return reader.read("products.xlsx", workbook);
    }

    private static void failsWith(Runnable action, ImportErrorCode code) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ImportException.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void cellsAreReadAsTextAndNumberCellsAreMarked() {
        RowSource source = read(xlsx(
                new Object[] {"sku", "price", "launchDate", "active", "name"},
                new Object[] {"A-1", new BigDecimal("12.50"), LocalDate.of(2024, 1, 1), true, "  Pen  "}));

        RowSource.Row row = source.rows().getFirst();
        assertThat(row.number()).isEqualTo(2);
        assertThat(row.cells()).isEqualTo(Map.of("sku", "A-1", "price", "12.5", "launchDate", "45292",
                "active", "true", "name", "Pen"));
        assertThat(row.numeric()).containsExactlyInAnyOrder("price", "launchDate");
    }

    @Test
    void onlyTheFirstSheetIsRead() {
        RowSource source = read(xlsx(
                sheet -> {
                    sheet.value(0, 0, "sku");
                    sheet.value(1, 0, "FIRST");
                },
                sheet -> {
                    sheet.value(0, 0, "sku");
                    sheet.value(1, 0, "SECOND");
                }));

        assertThat(source.rows()).extracting(r -> r.cells().get("sku")).containsExactly("FIRST");
    }

    @Test
    void emptyRowsBeforeTheHeaderAreSkippedAndRowNumbersAreTheSheets() {
        RowSource source = read(xlsx(sheet -> {
            sheet.value(2, 0, "sku");
            sheet.value(5, 0, "A-1");
        }));

        assertThat(source.headers()).containsExactly("sku");
        assertThat(source.rows()).extracting(RowSource.Row::number).containsExactly(6);
    }

    /** A formula written by a program, never opened in Excel, has no computed value in the file. */
    @Test
    void aFormulaWithoutAComputedValueIsMarked() {
        RowSource source = read(xlsx(sheet -> {
            sheet.value(0, 0, "sku");
            sheet.value(0, 1, "price");
            sheet.value(1, 0, "A-1");
            sheet.formula(1, 1, "2*3");
        }));

        assertThat(source.rows().getFirst().formulas()).containsExactly("price");
        assertThat(source.rows().getFirst().cells().get("price")).isEmpty();
    }

    @Test
    void somethingThatIsNotAWorkbookIsUnsupported() {
        failsWith(() -> read("%PDF-1.7 not a workbook".getBytes(StandardCharsets.US_ASCII)),
                ImportErrorCode.UNSUPPORTED_FILE);
        failsWith(() -> read(Workbooks.zipOfZeros("hello.txt", 10)), ImportErrorCode.UNSUPPORTED_FILE);
    }

    /** About 20 KB on the wire, 20 MB inflated: refused while counting, before the workbook parser runs. */
    @Test
    void aZipBombIsRefusedBeforeParsing() {
        byte[] bomb = Workbooks.zipOfZeros("xl/worksheets/sheet1.xml", 20 * 1024 * 1024);
        assertThat(bomb.length).isLessThan(100 * 1024);

        failsWith(() -> read(bomb), ImportErrorCode.UNZIPPED_TOO_LARGE);
    }

    /**
     * Why the guard uses commons-compress {@code ZipFile} (central directory) and not the JDK's streaming
     * {@code ZipInputStream}: the latter refuses STORED entries whose sizes follow in a data descriptor.
     */
    @Test
    void zipInputStreamRefusesAStoredEntryWithADataDescriptorButTheGuardReadsIt() {
        byte[] content = "<worksheet/>".getBytes(StandardCharsets.UTF_8);
        byte[] zip = Workbooks.storedEntryWithDataDescriptor("xl/worksheets/sheet1.xml", content);

        assertThatThrownBy(() -> {
            try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
                in.getNextEntry();
                in.readAllBytes();
            }
        }).isInstanceOf(ZipException.class).hasMessageContaining("only DEFLATED entries can have EXT descriptor");
        assertThat(ImportFileReader.inflatedSize(zip, 1024)).isEqualTo(content.length);
    }
}
