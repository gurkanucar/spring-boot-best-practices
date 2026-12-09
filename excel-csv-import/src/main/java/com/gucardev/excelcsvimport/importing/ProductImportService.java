package com.gucardev.excelcsvimport.importing;

import com.gucardev.excelcsvimport.product.Product;
import com.gucardev.excelcsvimport.product.ProductRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Imports products: every row is checked first, and only a file without a single error is saved - all of it,
 * in one transaction. A dry run does the same checks and saves nothing.
 *
 * <p>Columns: {@code sku} (required, the key), {@code name}, {@code price}, {@code launchDate}, {@code active},
 * {@code category}; header names are case-insensitive. A column that is not in the file keeps the stored value;
 * an empty cell clears it (not allowed for name, price and active).
 */
@Service
public class ProductImportService {

    static final List<String> COLUMNS = List.of("sku", "name", "price", "launchDate", "active", "category");
    private static final Pattern SKU = Pattern.compile("[A-Z0-9_-]{1,40}");
    private static final int MAX_NAME = 200;
    private static final int MAX_CATEGORY = 100;
    /** SKUs per {@code IN (...)} query. */
    private static final int CHUNK = 1_000;

    private final ImportFileReader reader;
    private final ProductRepository products;
    private final ImportProperties limits;
    private final TransactionTemplate readWrite;
    private final TransactionTemplate readOnly;

    public ProductImportService(ImportFileReader reader, ProductRepository products, ImportProperties limits,
                                PlatformTransactionManager transactions) {
        this.reader = reader;
        this.products = products;
        this.limits = limits;
        this.readWrite = new TransactionTemplate(transactions);
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
    }

    /**
     * Reads the file first, outside any transaction: parsing a large workbook takes a while, and no database
     * connection is held for it. Then plans and saves in one transaction (a dry run: plans in a read-only one).
     * Transaction templates rather than {@code @Transactional}, whose proxy a call from this class would bypass.
     */
    public ImportReport importFile(String filename, byte[] bytes, boolean dryRun) {
        RowSource source = reader.read(filename, bytes);
        if (dryRun) {
            return readOnly.execute(status -> plan(source)).report(false, limits.maxErrors());
        }
        return readWrite.execute(status -> {
            Plan plan = plan(source);
            if (!plan.errors().isEmpty()) {
                List<ImportError> listed = plan.report(false, limits.maxErrors()).errors();
                throw new ImportException(ImportErrorCode.IMPORT_INVALID, plan.errors().size()
                        + " error(s) in the file; nothing was saved", listed, plan.errors().size());
            }
            return apply(plan);
        });
    }

    /** One row's resulting product; {@code existing} is null for a new one. */
    record Planned(Product existing, String sku, String name, BigDecimal price, LocalDate launchDate,
                   boolean active, String category) {
    }

    /** What the file would do, and everything wrong with it. */
    record Plan(List<Planned> changes, int unchanged, List<ImportError> errors) {

        ImportReport report(boolean applied, int maxErrors) {
            int created = (int) changes.stream().filter(p -> p.existing() == null).count();
            return new ImportReport(applied, created, changes.size() - created, unchanged, errors.size(),
                    List.copyOf(errors.subList(0, Math.min(errors.size(), maxErrors))));
        }
    }

    /** Plans a file (for tests; {@link #importFile} reads and plans separately). */
    Plan plan(String filename, byte[] bytes) {
        RowSource source = reader.read(filename, bytes);
        return readOnly.execute(status -> plan(source));
    }

    /** Runs in the caller's transaction. */
    private Plan plan(RowSource source) {
        Map<String, String> columns = columns(source.headers());
        Map<String, Product> stored = stored(source, columns.get("sku"));
        List<Planned> changes = new ArrayList<>();
        List<ImportError> errors = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        int unchanged = 0;
        for (RowSource.Row row : source.rows()) {
            List<ImportError> rowErrors = new ArrayList<>(row.problems());
            Planned planned = row(row, columns, stored, seen, rowErrors::add);
            errors.addAll(rowErrors);
            if (!rowErrors.isEmpty()) {
                continue;
            }
            if (planned.existing() != null && same(planned.existing(), planned)) {
                unchanged++;
            } else {
                changes.add(planned);
            }
        }
        return new Plan(List.copyOf(changes), unchanged, List.copyOf(errors));
    }

    /** Saves a plan without errors: in the caller's transaction, or in its own. */
    ImportReport apply(Plan plan) {
        return readWrite.execute(status -> save(plan));
    }

    private ImportReport save(Plan plan) {
        List<Product> changed = new ArrayList<>();
        for (Planned p : plan.changes()) {
            Product product = p.existing();
            if (product == null) {
                product = new Product(p.sku(), p.name(), p.price(), p.launchDate(), p.active(), p.category());
            } else {
                product.update(p.name(), p.price(), p.launchDate(), p.active(), p.category());
            }
            changed.add(product);
        }
        try {
            products.saveAllAndFlush(changed);
        } catch (DataIntegrityViolationException e) {
            if (violates(e, Product.UNIQUE_SKU)) {
                throw new ImportException(ImportErrorCode.CONCURRENT_IMPORT, "Another import added one of these "
                        + "SKUs at the same time; nothing was saved. Run the import again.");
            }
            throw e;
        }
        return plan.report(true, limits.maxErrors());
    }

    // ------------------------------------------------------------------------------------------- columns

    /** Field name → the header as written; unknown and missing columns stop the import. */
    private static Map<String, String> columns(List<String> headers) {
        Map<String, String> columns = new LinkedHashMap<>();
        List<ImportError> errors = new ArrayList<>();
        for (String header : headers) {
            COLUMNS.stream().filter(c -> c.equalsIgnoreCase(header)).findFirst().ifPresentOrElse(
                    field -> columns.put(field, header),
                    () -> errors.add(new ImportError(0, header, "UNKNOWN_COLUMN",
                            "Not a column of products; known columns: " + String.join(", ", COLUMNS))));
        }
        if (!columns.containsKey("sku")) {
            errors.addFirst(new ImportError(0, "sku", "MISSING_COLUMN", "The sku column identifies each row"));
        }
        if (!errors.isEmpty()) {
            throw ImportException.invalid("The header row has errors", errors);
        }
        return columns;
    }

    private Map<String, Product> stored(RowSource source, String skuHeader) {
        List<String> skus = source.rows().stream().map(r -> sku(r.cells().get(skuHeader)))
                .filter(s -> !s.isEmpty()).distinct().toList();
        Map<String, Product> stored = new HashMap<>();
        for (int i = 0; i < skus.size(); i += CHUNK) {
            products.findBySkuIn(skus.subList(i, Math.min(skus.size(), i + CHUNK)))
                    .forEach(p -> stored.put(p.getSku(), p));
        }
        return stored;
    }

    private static String sku(String text) {
        return text == null ? "" : text.strip().toUpperCase(Locale.ROOT);
    }

    // ----------------------------------------------------------------------------------------------- rows

    /** The row's resulting product; problems go to {@code error} (the result is then meaningless). */
    private Planned row(RowSource.Row row, Map<String, String> columns, Map<String, Product> stored,
                        Map<String, Integer> seen, Consumer<ImportError> error) {
        int n = row.number();
        String sku = sku(row.cells().get(columns.get("sku")));
        if (sku.isEmpty()) {
            error.accept(new ImportError(n, "sku", "REQUIRED", "Required"));
        } else if (!SKU.matcher(sku).matches()) {
            error.accept(new ImportError(n, "sku", "INVALID_FORMAT", "Letters, digits, - and _ only, at most 40"));
        } else if (seen.putIfAbsent(sku, n) != null) {
            error.accept(new ImportError(n, "sku", "DUPLICATE", "Also on row " + seen.get(sku)));
        }
        Product existing = stored.get(sku);
        // start from the stored values (an absent column keeps them) or the defaults of a new product
        String name = existing == null ? null : existing.getName();
        BigDecimal price = existing == null ? null : existing.getPrice();
        LocalDate launchDate = existing == null ? null : existing.getLaunchDate();
        boolean active = existing == null || existing.isActive();
        String category = existing == null ? null : existing.getCategory();

        for (Map.Entry<String, String> column : columns.entrySet()) {
            String field = column.getKey();
            String text = row.cells().get(column.getValue());
            if (field.equals("sku")) {
                continue;
            }
            if (row.formulas().contains(column.getValue())) {
                error.accept(new ImportError(n, field, "FORMULA_NOT_COMPUTED", "A formula without a computed value "
                        + "in the file: open and save it in Excel, or paste the values"));
                continue;
            }
            boolean numeric = row.numeric().contains(column.getValue());
            if (text.isEmpty()) {
                // an empty cell clears the value
                switch (field) {
                    case "launchDate" -> launchDate = null;
                    case "category" -> category = null;
                    default -> error.accept(new ImportError(n, field, "REQUIRED", "Required; cannot be cleared"));
                }
                continue;
            }
            switch (field) {
                case "name" -> name = text.length() <= MAX_NAME ? text
                        : fail(error, n, field, "TOO_LONG", "At most " + MAX_NAME + " characters");
                case "price" -> price = typed(CellValues.price(text, numeric), error, n, field);
                case "launchDate" -> launchDate = typed(CellValues.date(text, numeric), error, n, field);
                case "active" -> active = Boolean.TRUE.equals(typed(CellValues.bool(text), error, n, field));
                case "category" -> category = text.length() <= MAX_CATEGORY ? text
                        : fail(error, n, field, "TOO_LONG", "At most " + MAX_CATEGORY + " characters");
                default -> throw new IllegalStateException(field);
            }
        }
        if (existing == null && SKU.matcher(sku).matches()) {
            if (!columns.containsKey("name")) {
                error.accept(new ImportError(n, "name", "REQUIRED", "Required for a new product"));
            }
            if (!columns.containsKey("price")) {
                error.accept(new ImportError(n, "price", "REQUIRED", "Required for a new product"));
            }
        }
        return new Planned(existing, sku, name, price, launchDate, active, category);
    }

    private static <T> T typed(CellValues.Result<T> result, Consumer<ImportError> error, int row, String field) {
        if (!result.ok()) {
            error.accept(new ImportError(row, field, result.code(), result.message()));
        }
        return result.value();
    }

    private static <T> T fail(Consumer<ImportError> error, int row, String field, String code, String message) {
        error.accept(new ImportError(row, field, code, message));
        return null;
    }

    private static boolean same(Product product, Planned planned) {
        return product.getName().equals(planned.name())
                && product.getPrice().compareTo(planned.price()) == 0
                && Objects.equals(product.getLaunchDate(), planned.launchDate())
                && product.isActive() == planned.active()
                && Objects.equals(product.getCategory(), planned.category());
    }

    /** Whether the named constraint is the one violated (the name appears in the driver's message). */
    private static boolean violates(Throwable e, String constraint) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().toLowerCase(Locale.ROOT).contains(constraint)) {
                return true;
            }
        }
        return false;
    }
}
