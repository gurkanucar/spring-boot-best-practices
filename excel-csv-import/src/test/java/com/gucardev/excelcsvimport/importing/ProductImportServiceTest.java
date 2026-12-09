package com.gucardev.excelcsvimport.importing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import com.gucardev.excelcsvimport.product.Product;
import com.gucardev.excelcsvimport.product.ProductRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "product-import.max-errors=3")
@Import(ProductImportServiceTest.ReadSpy.class)
class ProductImportServiceTest {

    @Autowired
    ProductImportService imports;

    @Autowired
    ProductRepository products;

    @Autowired
    PlatformTransactionManager transactions;

    @BeforeEach
    void stored() {
        products.deleteAll();
        products.save(new Product("A-1", "Pen", new BigDecimal("1.00"), LocalDate.of(2024, 1, 1), true, "Office"));
        products.save(new Product("A-2", "Ink", new BigDecimal("2.00"), null, true, null));
    }

    private ImportReport csv(String text, boolean dryRun) {
        return imports.importFile("products.csv", text.getBytes(StandardCharsets.UTF_8), dryRun);
    }

    private Product product(String sku) {
        return products.findBySkuIn(List.of(sku)).stream().findFirst().orElseThrow();
    }

    private static List<ImportError> errors(Throwable e) {
        return ((ImportException) e).errors();
    }

    @Test
    void rowsAreMatchedBySkuAndCounted() {
        ImportReport report = csv("sku,name,price\nA-1,Pen,1\nA-2,Blue ink,2.00\nA-3,Pad,3.5\n", false);

        assertThat(report).isEqualTo(new ImportReport(true, 1, 1, 1, 0, List.of()));
        assertThat(product("A-2").getName()).isEqualTo("Blue ink");
        assertThat(product("A-3").getPrice()).isEqualByComparingTo("3.5");
        assertThat(product("A-3").isActive()).isTrue();
    }

    @Test
    void anAbsentColumnKeepsTheStoredValue() {
        csv("sku,price\nA-1,5\n", false);

        Product pen = product("A-1");
        assertThat(pen.getPrice()).isEqualByComparingTo("5");
        assertThat(pen.getName()).isEqualTo("Pen");
        assertThat(pen.getCategory()).isEqualTo("Office");
        assertThat(pen.getLaunchDate()).isEqualTo(LocalDate.of(2024, 1, 1));
    }

    @Test
    void anEmptyCellClearsAnOptionalValue() {
        csv("sku,category,launchDate\nA-1,,\n", false);

        assertThat(product("A-1").getCategory()).isNull();
        assertThat(product("A-1").getLaunchDate()).isNull();
    }

    @Test
    void anEmptyCellCannotClearARequiredValue() {
        assertThatThrownBy(() -> csv("sku,name,price,active\nA-1,,,\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::row, ImportError::field, ImportError::code)
                        .containsExactly(tuple(2, "name", "REQUIRED"), tuple(2, "price", "REQUIRED"),
                                tuple(2, "active", "REQUIRED")));
    }

    @Test
    void aNewRowNeedsANameAndAPrice() {
        assertThatThrownBy(() -> csv("sku,name\nNEW-1,Pad\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::field, ImportError::code)
                        .containsExactly(tuple("price", "REQUIRED")));
    }

    @Test
    void skusAreCheckedComparedCaseInsensitivelyAndStoredUpperCase() {
        assertThatThrownBy(() -> csv("sku,name,price\nb-1,Pad,1\nB-1 ,Pad,1\nA 1,Pad,1\n,Pad,1\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::row, ImportError::code)
                        .containsExactly(tuple(3, "DUPLICATE"), tuple(4, "INVALID_FORMAT"), tuple(5, "REQUIRED")));

        csv("sku,name,price\nb-1,Pad,1\n", false);
        assertThat(product("B-1").getName()).isEqualTo("Pad");
    }

    @Test
    void headersAreCheckedAndMatchedCaseInsensitively() {
        assertThatThrownBy(() -> csv("name,colour\nPen,red\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::field, ImportError::code)
                        .containsExactly(tuple("sku", "MISSING_COLUMN"), tuple("colour", "UNKNOWN_COLUMN")));

        csv("SKU,Name,LaunchDate\nA-1,Pen,2025-06-30\n", false);
        assertThat(product("A-1").getLaunchDate()).isEqualTo(LocalDate.of(2025, 6, 30));
    }

    @Test
    void typingAndReadingProblemsCarryTheirRow() {
        assertThatThrownBy(() -> csv("sku,price,active,name\nA-1,1.234,yes,Pen\nA-2,2,maybe,Ink,extra\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::row, ImportError::field, ImportError::code)
                        .containsExactly(tuple(2, "price", "AMBIGUOUS_NUMBER"), tuple(3, "column 5", "EXTRA_CELL"),
                                tuple(3, "active", "INVALID_BOOLEAN")));
    }

    @Test
    void oneBadRowAndNothingIsSaved() {
        assertThatThrownBy(() -> csv("sku,name,price\nA-1,Changed,1\nA-9,New,x\nA-8,New,1\n", false))
                .isInstanceOfSatisfying(ImportException.class,
                        e -> assertThat(e.code()).isEqualTo(ImportErrorCode.IMPORT_INVALID));

        assertThat(products.count()).isEqualTo(2);
        assertThat(product("A-1").getName()).isEqualTo("Pen");
    }

    @Test
    void aDryRunReportsAndNeverSaves() {
        ImportReport clean = csv("sku,name,price\nA-1,Changed,1\nA-9,New,1\n", true);
        assertThat(clean).isEqualTo(new ImportReport(false, 1, 1, 0, 0, List.of()));

        ImportReport withErrors = csv("sku,name,price\nA-1,Changed,1\nA-8,New,x\n", true);
        assertThat(withErrors.applied()).isFalse();
        assertThat(withErrors.errorCount()).isEqualTo(1);
        assertThat(withErrors.errors()).extracting(ImportError::code).containsExactly("INVALID_NUMBER");

        assertThat(products.count()).isEqualTo(2);
        assertThat(product("A-1").getName()).isEqualTo("Pen");
    }

    @Test
    void theReportListsTheFirstErrorsAndCountsThemAll() {
        assertThatThrownBy(() -> csv("sku,name,price\nX1,a,x\nX2,a,x\nX3,a,x\nX4,a,x\nX5,a,x\n", false))
                .isInstanceOfSatisfying(ImportException.class, e -> {
                    assertThat(e.errors()).hasSize(3);
                    assertThat(e.errorCount()).isEqualTo(5);
                });
    }

    @Test
    void workbookCellsAreTypedByTheirKind() {
        byte[] workbook = Workbooks.xlsx(sheet -> {
            sheet.value(0, 0, "sku");
            sheet.value(0, 1, "launchDate");
            sheet.value(0, 2, "price");
            sheet.value(0, 3, "active");
            sheet.value(1, 0, "A-1");
            sheet.value(1, 1, LocalDate.of(2025, 3, 1));
            sheet.value(1, 2, 7.25);
            sheet.value(1, 3, false);
            sheet.value(2, 0, "A-2");
            sheet.value(2, 1, "2025");
            sheet.formula(2, 2, "1+1");
        });

        assertThatThrownBy(() -> imports.importFile("products.xlsx", workbook, false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::row, ImportError::field, ImportError::code)
                        .containsExactly(tuple(3, "launchDate", "INVALID_DATE"),
                                tuple(3, "price", "FORMULA_NOT_COMPUTED"),
                                // the active column is in the file, and an empty cell cannot clear it
                                tuple(3, "active", "REQUIRED")));

        ImportReport dryRun = imports.importFile("products.xlsx", workbook, true);
        assertThat(dryRun.updated()).isEqualTo(1);
    }

    /** Both imports see NEW-1 as new; the unique constraint stops the second, which gets 409, not 500. */
    @Test
    void aSkuAddedByAnotherImportMeanwhileIs409() {
        ProductImportService.Plan plan = imports.plan("products.csv",
                "sku,name,price\nNEW-1,Pad,1\n".getBytes(StandardCharsets.UTF_8));
        products.save(new Product("NEW-1", "Other", BigDecimal.ONE, null, true, null));

        assertThatThrownBy(() -> imports.apply(plan)).isInstanceOfSatisfying(ImportException.class,
                e -> assertThat(e.code()).isEqualTo(ImportErrorCode.CONCURRENT_IMPORT));
        assertThat(product("NEW-1").getName()).isEqualTo("Other");
    }

    /** A SKU that is not valid is the only error of its row: it is not also a "new product" missing values. */
    @Test
    void anInvalidSkuIsNotAlsoANewProduct() {
        assertThatThrownBy(() -> csv("sku,price\nA 1,5\n", false))
                .satisfies(e -> assertThat(errors(e)).extracting(ImportError::field, ImportError::code)
                        .containsExactly(tuple("sku", "INVALID_FORMAT")));
    }

    /**
     * The other import has inserted NEW-2 and not committed yet: this import cannot see it, plans it as new,
     * and its insert waits on the unique index until the other commits - then fails as a duplicate: 409.
     */
    @Test
    void anImportOverlappingAnotherOneIs409() throws Exception {
        CountDownLatch inserted = new CountDownLatch(1);
        CompletableFuture<Void> other = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactions).executeWithoutResult(status -> {
                    products.saveAndFlush(new Product("NEW-2", "Other", BigDecimal.ONE, null, true, null));
                    inserted.countDown();
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        assertThat(inserted.await(10, TimeUnit.SECONDS)).isTrue();

        assertThatThrownBy(() -> csv("sku,name,price\nNEW-2,Pad,1\n", false))
                .isInstanceOfSatisfying(ImportException.class,
                        e -> assertThat(e.code()).isEqualTo(ImportErrorCode.CONCURRENT_IMPORT));
        other.get(10, TimeUnit.SECONDS);
        assertThat(product("NEW-2").getName()).isEqualTo("Other");
    }

    /** Parsing a large workbook takes a while; no database connection is held for it. */
    @Test
    void theFileIsReadOutsideAnyTransaction() {
        ReadSpy.readInTransaction = null;

        csv("sku,name,price\nA-1,Pen,1\n", false);
        assertThat(ReadSpy.readInTransaction).isFalse();
        csv("sku,name,price\nA-1,Pen,1\n", true);
        assertThat(ReadSpy.readInTransaction).isFalse();
    }

    @TestConfiguration
    static class ReadSpy {

        static volatile Boolean readInTransaction;

        @Bean
        @Primary
        ImportFileReader spyingReader(ImportProperties limits) {
            return new ImportFileReader(limits) {
                @Override
                public RowSource read(String filename, byte[] bytes) {
                    readInTransaction = TransactionSynchronizationManager.isActualTransactionActive();
                    return super.read(filename, bytes);
                }
            };
        }
    }
}
