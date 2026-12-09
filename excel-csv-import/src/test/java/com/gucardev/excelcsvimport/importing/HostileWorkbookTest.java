package com.gucardev.excelcsvimport.importing;

import static com.gucardev.excelcsvimport.importing.Workbooks.text;
import static com.gucardev.excelcsvimport.importing.Workbooks.withSheetData;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

/**
 * Small workbooks that are cheap to upload and expensive to read. The zip-bomb check does not catch them: they
 * are small even inflated. The reader pads a row's cells up to the column of its last cell, and keeps that
 * width for the rows after it.
 */
class HostileWorkbookTest {

    /** 100 rows, 10 columns: a budget of 10 x 100 x 10 cell slots. */
    private final ImportFileReader reader = new ImportFileReader(
            new ImportProperties(100, 10, 100, DataSize.ofMegabytes(1), 200));

    private RowSource read(String sheetData) {
        return reader.read("products.xlsx", withSheetData(sheetData));
    }

    @Test
    void aWorkbookOfOrdinaryRowsIsRead() {
        RowSource source = read("<row r=\"1\">" + text("A1", "sku") + "</row><row r=\"2\">" + text("A2", "A-1")
                + "</row>");

        assertThat(source.rows()).extracting(r -> r.cells().get("sku")).containsExactly("A-1");
    }

    /** Column FPMZHIW is number 2,050,000,001: the reader would add two billion empty cells to the row. */
    @Test
    void aCellBeyondExcelsLastColumnIsRefusedBeforeReading() {
        assertThatThrownBy(() -> read("<row r=\"1\">" + text("A1", "sku") + "<c r=\"FPMZHIW1\"/></row>"))
                .isInstanceOfSatisfying(ImportException.class,
                        e -> assertThat(e.code()).isEqualTo(ImportErrorCode.UNSUPPORTED_FILE));
    }

    /** 600 rows with a styled cell in the last column (XFD, 16,384): ten million cell slots for 600 cells. */
    @Test
    void rowsReachingFarRightAreRefusedBeforeReading() {
        StringBuilder rows = new StringBuilder("<row r=\"1\">" + text("A1", "sku") + "</row>");
        for (int r = 2; r <= 600; r++) {
            rows.append("<row r=\"").append(r).append("\"><c r=\"XFD").append(r).append("\" s=\"0\"/></row>");
        }

        assertThatThrownBy(() -> read(rows.toString()))
                .satisfies(e -> assertThat(((ImportException) e).errors()).extracting(ImportError::code)
                        .containsExactly("TOO_MANY_CELLS"));
    }

    /** {@code 1E+999999999} is a valid number; written out in full it is a billion characters. */
    @Test
    void aNumberWithAHugeExponentStaysShort() {
        RowSource source = read("<row r=\"1\">" + text("A1", "sku") + text("B1", "price") + "</row><row r=\"2\">"
                + text("A2", "A-1") + "<c r=\"B2\"><v>1E+999999999</v></c></row>");

        assertThat(source.rows().getFirst().cells().get("price")).isEqualTo("1E+999999999");
    }
}
