package com.gucardev.excelcsvimport.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class CsvReadingTest {

    /** Small limits: 3 rows, 4 columns, 10 characters a cell. */
    private final ImportFileReader reader = new ImportFileReader(
            new ImportProperties(3, 4, 10, DataSize.ofMegabytes(1), 200));

    private RowSource read(String csv) {
        return reader.read("products.csv", csv.getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> codes(Throwable e) {
        return ((ImportException) e).errors().stream().map(ImportError::code).toList();
    }

    @Test
    void commaAndSemicolonAreDetectedFromTheHeader() {
        assertThat(read("sku,name\nA-1,Pen\n").rows().getFirst().cells()).isEqualTo(Map.of("sku", "A-1", "name", "Pen"));
        assertThat(read("sku;name\nA-1;Pen, blue\n").rows().getFirst().cells())
                .isEqualTo(Map.of("sku", "A-1", "name", "Pen, blue"));
    }

    @Test
    void aByteOrderMarkIsNotPartOfTheFirstHeader() {
        assertThat(read("\uFEFFsku,name\nA-1,Pen\n").headers()).containsExactly("sku", "name");
    }

    /** Excel's plain "CSV" in a Turkish locale is Windows-1254: guessing it would corrupt every "ş". */
    @Test
    void aFileThatIsNotUtf8IsRefusedWithAHint() {
        byte[] windows1254 = "sku,name\nA-1,Kurşun kalem\n".getBytes(Charset.forName("windows-1254"));

        assertThatThrownBy(() -> reader.read("products.csv", windows1254))
                .isInstanceOfSatisfying(ImportException.class, e -> {
                    assertThat(e.code()).isEqualTo(ImportErrorCode.NOT_UTF8);
                    assertThat(e.getMessage()).contains("CSV UTF-8");
                });
    }

    @Test
    void aQuotedCellKeepsItsNewlineAndDelimiterAndRowNumbersFollowTheLines() {
        RowSource source = read("sku,name\nA-1,\"Pen,\nblue\"\n\nA-2,Ink\n");

        assertThat(source.rows()).extracting(RowSource.Row::number).containsExactly(2, 5);
        assertThat(source.rows().getFirst().cells().get("name")).isEqualTo("Pen,\nblue");
    }

    /** Old Mac files end lines with a bare CR: still one line each. */
    @Test
    void rowNumbersCountCrAndCrLfLineEndsToo() {
        assertThat(read("sku,name\rA-1,Pen\r\rA-2,Ink\r").rows()).extracting(RowSource.Row::number)
                .containsExactly(2, 4);
        assertThat(read("sku,name\r\nA-1,Pen\r\n\r\nA-2,Ink\r\n").rows()).extracting(RowSource.Row::number)
                .containsExactly(2, 4);
    }

    @Test
    void blankLinesAndRowsOfEmptyCellsAreSkipped() {
        assertThat(read("\n\nsku,name\n\n,\nA-1,Pen\n").rows()).extracting(RowSource.Row::number).containsExactly(6);
    }

    @Test
    void aFileWithoutAHeaderIsInvalid() {
        assertThatThrownBy(() -> read("\n , \n"))
                .satisfies(e -> assertThat(codes(e)).containsExactly("EMPTY_FILE"));
    }

    @Test
    void headerProblemsAreReportedTogether() {
        assertThatThrownBy(() -> read("sku,,name,SKU\nA-1,,Pen,A-1\n"))
                .satisfies(e -> assertThat(codes(e)).containsExactly("EMPTY_HEADER", "DUPLICATE_HEADER"));
        assertThatThrownBy(() -> read("a,b,c,d,e\n1,2,3,4,5\n"))
                .satisfies(e -> assertThat(codes(e)).containsExactly("TOO_MANY_COLUMNS"));
    }

    @Test
    void trailingEmptyHeadersAreIgnored() {
        assertThat(read("sku,name,,\nA-1,Pen,,\n").headers()).containsExactly("sku", "name");
    }

    @Test
    void moreRowsThanTheLimitStopTheImport() {
        assertThatThrownBy(() -> read("sku\nA\nB\nC\nD\n"))
                .satisfies(e -> assertThat(codes(e)).containsExactly("TOO_MANY_ROWS"));
        assertThat(read("sku\nA\nB\nC\n").rows()).hasSize(3);
    }

    @Test
    void aTooLongCellAndACellWithoutAHeaderAreRowProblems() {
        RowSource source = read("sku,name\nA-1,Pen of eleven\nA-2,Ink,red\n");

        assertThat(source.rows().get(0).problems()).extracting(ImportError::row, ImportError::field, ImportError::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2, "name", "TOO_LONG"));
        assertThat(source.rows().get(1).problems()).extracting(ImportError::field, ImportError::code)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("column 3", "EXTRA_CELL"));
    }

    @Test
    void anUnclosedQuoteIsInvalid() {
        assertThatThrownBy(() -> read("sku,name\nA-1,\"Pen\n"))
                .satisfies(e -> assertThat(codes(e)).containsExactly("MALFORMED_CSV"));
    }

    @Test
    void onlyXlsxAndCsvAreAccepted() {
        assertThatThrownBy(() -> reader.read("products.txt", "sku\nA\n".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOfSatisfying(ImportException.class,
                        e -> assertThat(e.code()).isEqualTo(ImportErrorCode.UNSUPPORTED_FILE));
    }
}
