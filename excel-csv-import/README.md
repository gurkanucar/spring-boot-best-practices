# excel-csv-import

Bulk import of products from `.xlsx` and `.csv` files, done safely: every row is checked before anything
is saved, nothing is guessed, and a hostile or oversized file is stopped early.

Spring Boot 4.1, Java 25, Spring Data JPA, H2. [fastexcel-reader](https://github.com/dhatim/fastexcel)
(streaming, no Apache POI) for `.xlsx`, Apache Commons CSV for `.csv`, Apache Commons Compress for the
zip-bomb check.

## Running

```bash
./mvnw spring-boot:run
```

Starts on `http://localhost:8080` with an empty H2 database. `samples/` has CSV files for every case and
`requests.http` uploads them. For an `.xlsx`, open `samples/products.csv` in Excel and save it as a workbook.

## Endpoint catalog

| Method & path | Purpose |
|---|---|
| `POST /api/products/imports` (multipart `file`, `dryRun=false`) | Import an `.xlsx` or `.csv`; `200` with a report, `422` with the errors (nothing saved) |
| `GET /api/products?page=0&size=50` | The products, by SKU |

The target is one table:

| Column | Type | Rules |
|---|---|---|
| `sku` | text | The key of a row. Required, `[A-Za-z0-9_-]`, at most 40; matched case-insensitively and stored upper-case |
| `name` | text | Required, at most 200 |
| `price` | number | Required, not negative, at most two decimals |
| `launchDate` | date | Optional, `yyyy-MM-dd` |
| `active` | boolean | Required, `true` for a new product when the column is absent |
| `category` | text | Optional, at most 100 |

Header names are case-insensitive (`SKU`, `LaunchDate` are fine); any other column is an error.

A successful import (a dry run returns the same with `"applied": false`, and its errors, if any):

```json
{ "applied": true, "created": 1, "updated": 1, "unchanged": 0, "errorCount": 0, "errors": [] }
```

A file with errors - `samples/products-with-errors.csv`:

```json
{
  "status": 422,
  "title": "Unprocessable Content",
  "detail": "6 error(s) in the file; nothing was saved",
  "code": "IMPORT_INVALID",
  "errorCount": 6,
  "errors": [
    { "row": 2, "field": "price", "code": "AMBIGUOUS_NUMBER", "message": "\"1.250\" could be read with a thousands separator or a decimal point; write 1234 or 1.23 (a dot for decimals, no thousands separators)" },
    { "row": 3, "field": "name", "code": "REQUIRED", "message": "Required; cannot be cleared" },
    { "row": 3, "field": "launchDate", "code": "INVALID_DATE", "message": "Not a date; write it as yyyy-MM-dd, e.g. 2024-01-31" },
    { "row": 3, "field": "active", "code": "INVALID_BOOLEAN", "message": "Use true/false, yes/no, evet/hayır or 1/0" },
    { "row": 4, "field": "sku", "code": "DUPLICATE", "message": "Also on row 2" },
    { "row": 4, "field": "active", "code": "REQUIRED", "message": "Required; cannot be cleared" }
  ]
}
```

`row` is the row number the user sees in Excel or a text editor (the header is row 1, blank lines count);
`row: 0` is the file as a whole. Every error response is an RFC 9457 problem with a `code`.

## The pipeline

```text
 multipart file ─► size limit (container, 413 FILE_TOO_LARGE)
        │
        ▼
 .xlsx ─► count inflated bytes (413 UNZIPPED_TOO_LARGE) ─► measure the cell grid ──┐
                       (415 / 422 TOO_MANY_CELLS) ─► first sheet, streamed ──────┤
 .csv  ─► strict UTF-8 (415 NOT_UTF8) ─► strip BOM ─► detect ; or , ─► parse ──────┤
 other ─► 415 UNSUPPORTED_FILE                                                    │
                                                                                  ▼
                      RowSource: header + non-blank rows as trimmed text
                      (header rules, row / column / cell limits)                  │
                                                                                  ▼
                      ── no transaction until here: no connection held while parsing ──
                      Plan: per row - typed values, merged with the stored product,
                      created / updated / unchanged, or errors                    │
                                                                                  ▼
          dry run ─► 200 report (nothing saved)       errors ─► 422 (nothing saved)
          no errors ─► saveAllAndFlush in one transaction ─► 200 report
                                    └─ another import added a SKU meanwhile ─► 409 CONCURRENT_IMPORT
```

Reading (`ImportFileReader`) knows nothing about products: it turns either format into the same
`RowSource`. Typing (`CellValues`) and the product rules (`ProductImportService`) work on that, so both
formats get exactly the same checks.

## Pitfalls, and the file that triggers each

**Numbers are read as written, never guessed.** In a Turkish locale `1.234` means one thousand two hundred
thirty-four; elsewhere it is one point two three four. A CSV has only text, so the import cannot know.
`1.234`, `12.345` and `1.234.567` are refused as `AMBIGUOUS_NUMBER`; `1,5`, `12 TL` and `1e3` as
`INVALID_NUMBER`. Write `1234.50`. In a workbook a number cell holds a real number, so there is no doubt -
`1.234` there is simply `TOO_PRECISE` for a price.

**Dates are `yyyy-MM-dd`, or a real Excel date.** Excel stores a date as a number cell holding a day count
(`45292` is 2024-01-01). Only number cells are converted that way: the text `2024` in a date column is
`INVALID_DATE`, not day 2024 (a date in 1905), and `29.02.2024` is refused rather than read day-first or
month-first. `2023-02-29` is refused too: the parser does not roll it over to March 1.

**Booleans** accept `true/false`, `yes/no`, `evet/hayır` and `1/0`, any case.

**Absent column vs empty cell.** `samples/prices-only.csv` has only `sku,price`: it changes prices and keeps
every other value. An empty cell, on the other hand, clears the value - `launchDate` and `category` become
empty; `name`, `price` and `active` cannot be cleared (`REQUIRED`). Without this distinction a "prices
only" file would wipe out names, or there would be no way to clear a value.

**All or nothing.** One bad row and nothing is saved, so a file is never half imported and can be fixed and
sent again as a whole. A **dry run** (`dryRun=true`) runs every check and returns the report - with the
errors, at `200` - without saving: it shows what an import would create, update and leave unchanged.
At most 200 errors are listed; `errorCount` has them all.

**CSV encoding.** Excel's plain "CSV" is written in the Windows code page - Windows-1254 for Turkish - and
`Kurşun` arrives as `Kur?un` or worse if it is decoded as UTF-8 leniently. The import decodes strictly
and refuses a file that is not UTF-8 (`samples/products-windows-1254.csv`) with a hint: save as
"CSV UTF-8". The byte-order mark Excel puts at the start of a UTF-8 CSV is removed, otherwise the first
header would be `\uFEFFsku` and "unknown".

**CSV delimiter.** Excel in a Turkish locale writes `;` (the comma is the decimal separator). The delimiter
is taken from the header line: `;` when it has more semicolons than commas
(`samples/products-semicolon.csv`). Quoted cells may contain the delimiter and line breaks; the reported
row number is still the line the row starts on. Lines may end with LF, CRLF or a bare CR (old Mac files);
each counts as one line.

**Formulas are never evaluated.** A formula cell is read from the value Excel stored when it last saved the
file. A workbook written by a program and never opened in Excel has no such value: that is
`FORMULA_NOT_COMPUTED`, not an empty cell (which would silently clear the value). A formula's value is
read as text, so a computed date must be pasted as a value.

**Duplicates inside the file** (`b-1` and `B-1 `) are reported on the later row as `DUPLICATE`; otherwise
the database's unique constraint would fail the whole transaction with a `500`.

**Two imports at the same time.** Both may see SKU `NEW-1` as new. The unique constraint `uk_product_sku`
stops the second at `saveAllAndFlush`; only that constraint is turned into `409 CONCURRENT_IMPORT`
(nothing of the second import is saved, it can simply be run again). This holds while the first is still
running: the second cannot see the uncommitted SKU, plans it as new, and its insert waits on the unique
index until the first commits - then fails as a duplicate (`ProductImportServiceTest` runs both at once).

**Blank rows and stray cells.** Blank lines, rows of empty cells and trailing empty columns (Excel's "used
range") are skipped. A value in a column without a header is an error (`EXTRA_CELL`): it would otherwise be
dropped without anyone noticing.

## Limits and the zip bomb

| Limit | Default | When exceeded |
|---|---|---|
| File size (`spring.servlet.multipart.max-file-size`) | 5 MB | `413 FILE_TOO_LARGE` |
| Inflated size of an `.xlsx` (`product-import.max-unzipped`) | 50 MB | `413 UNZIPPED_TOO_LARGE`, before parsing |
| Data rows (`product-import.max-rows`) | 10 000 | `422 TOO_MANY_ROWS`, reading stops there |
| Rows read, rows of empty cells included (a CSV's empty lines are skipped by the parser) | 10 × max rows | `422 TOO_MANY_ROWS` |
| Cell grid of an `.xlsx`, as the reader allocates it | 10 × max rows × max columns | `422 TOO_MANY_CELLS`, before parsing |
| Column of any `.xlsx` cell | XFD (16 384) | `415 UNSUPPORTED_FILE`, before parsing |
| Columns (`product-import.max-columns`) | 50 | `422 TOO_MANY_COLUMNS` |
| Characters in a cell (`product-import.max-cell-length`) | 4 096 | `TOO_LONG` on that cell |
| Errors listed (`product-import.max-errors`) | 200 | the rest are only counted in `errorCount` |

`server.tomcat.max-swallow-size` is raised to 20 MB: after refusing a too large upload Tomcat must read the
rest of the request before it can answer, and past that limit it resets the connection - the client would
see a network error instead of the `413` (see [file-operations-io](../file-operations-io/)).

**An `.xlsx` is a zip.** A 20 KB upload can inflate to gigabytes of XML (a zip bomb), so the file size limit
alone protects nothing. Before the workbook parser sees the file, every entry is inflated once into a
small buffer and the bytes actually produced are counted - not the sizes the archive declares, which a
bomb lies about - and the import stops as soon as the count passes the limit. `XlsxReadingTest` sends
20 MB of zeros packed into about 20 KB and is refused with a 1 MB limit.

**Small files that are expensive to read.** The workbook reader pads every row with empty cells up to the
column of its last cell, and allocates each later row that wide too. A few hundred bytes with one cell at
column `FPMZHIW` (number 2,050,000,001 - the reader parses column letters without a limit) asked for two
billion cells and ended in `OutOfMemoryError`, a `500` that also endangers every other request in the JVM.
Thousands of rows with one formatted cell in column XFD do the same more slowly. Neither is a zip bomb:
they are small even inflated. So a second pass, before parsing, reads only the cell references of the
sheets (StAX, streaming, DTDs off) and refuses a column past Excel's last one, or a grid larger than
10 × max rows × max columns cells as the reader would allocate it. Likewise a number cell holding
`1E+999999999` is kept in that form: written out in full it would be a billion characters
(`HostileWorkbookTest`).

The check uses Commons Compress `ZipFile` over the bytes in memory, which reads the central directory at the
end of the archive. The JDK's streaming `java.util.zip.ZipInputStream` reads entry by entry from the front
and throws `only DEFLATED entries can have EXT descriptor` on an uncompressed (STORED) entry whose sizes
follow its data in a data descriptor - a valid layout that streaming writers produce. The test builds such a
zip by hand and shows both behaviours. It is not a corner case: `ZipInputStream` also fails on the
workbooks fastexcel itself writes (`invalid entry size (expected 0 but got 972 bytes)`), so the test helper
that edits them uses `ZipFile` too.

## Tests

```bash
./mvnw test
```

| Test | What it shows |
|---|---|
| `CsvReadingTest` | Delimiter detection, BOM, strict UTF-8 with the hint, quoted newlines and row numbers, blank rows, header rules, row / column / cell limits, unclosed quotes |
| `XlsxReadingTest` | Real workbooks written with fastexcel: number cells, first sheet only, formulas without a value, files that are not workbooks, the zip bomb, `ZipInputStream` vs `ZipFile` |
| `CellValuesTest` | Every number, date and boolean rule above, with the example that triggers it |
| `HostileWorkbookTest` | Hand-written sheet XML: a column past XFD, rows reaching far right, a number with a huge exponent |
| `ProductImportServiceTest` | Created / updated / unchanged, absent column vs empty cell, required values, SKU rules and duplicates, header rules, all or nothing, dry run, error cap, workbook typing, the concurrent-import `409` (also with both imports running), no transaction while the file is read |
| `ImportApiTest` | The HTTP contract: `200`, `422`, `415`, `413` for the zip bomb, `400` without a file, a code for every Spring MVC error |
| `UploadLimitTest` | The multipart size limit over a real connection (MockMvc skips multipart parsing) |

## Deliberate simplifications

- **The file is read into memory** (bounded by the 5 MB upload limit), and every row is planned before
  anything is saved. Much larger files would be streamed to a temporary file and imported in chunks - and
  then "all or nothing" needs a staging table instead of one transaction.
- **Synchronous.** A 10 000-row import answers within the request. Bigger imports belong in a background job
  with a status endpoint (see the JobRunr demos).
- **Last writer wins on updates.** Two imports updating the same product do not conflict; only inserts of
  the same SKU do. An `@Version` column would turn concurrent updates into a `409` too.
- **One fixed table.** A real import would usually be driven by a column definition (name, type, required)
  shared with the rest of the application.
- **Only `.xlsx`.** No `.xls` (the old binary format needs Apache POI) and no `.ods`.
