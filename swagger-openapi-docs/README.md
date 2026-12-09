# Spring Boot Swagger / OpenAPI Documentation Example

A teaching catalog for springdoc-openapi / Swagger v3 annotations: per-field `@Schema`
examples, named request-body `@ExampleObject` variants, documented response codes,
`@ParameterObject` flattening, and the two ways to hide something from the generated
doc without taking the endpoint itself offline. Responses follow a standard shape:
`{data, meta}` on success (with an optional `meta.notice`) and RFC 9457 problems on errors, and the error responses in the
document are generated from the same error-code catalogue the exception handler uses.

A single `Product` resource (in-memory, no database) is documented every way that
matters, and `OpenApiDocsTest` replays the generated `/v3/api-docs` document against
the running app - so a broken or misleading annotation fails a test, not just a
Swagger UI screenshot.

Spring Boot 4.1.1 · Java 25 · springdoc-openapi 3.1.1

## Running

```bash
cd swagger-openapi-docs
./mvnw spring-boot:run
```

The app starts on port `8086`.

- Swagger UI: http://localhost:8086/swagger-ui.html
- Raw OpenAPI document: http://localhost:8086/v3/api-docs

## Endpoint catalog

| Endpoint | Technique demonstrated |
|---|---|
| `GET /api/products` | `@ParameterObject` (pagination flattened into `page`/`size` query params) + a `@Parameter(hidden = true)` header |
| `GET /api/products/slow` | A plain documented 200, useful for trying Swagger UI's "display request duration" |
| `GET /api/products/exception` | A `500 INTERNAL_ERROR` problem with a real exception behind it (and no leaked message) |
| `GET /api/products/{id}` | Path variable `@Parameter` with an example; `404 PRODUCT_NOT_FOUND` from `@ApiErrorCodes` |
| `POST /api/products` | `@Schema`-annotated request/response DTOs; two named `@ExampleObject` request bodies (valid / fails validation); `409 SKU_TAKEN`, `422 VALIDATION_FAILED` |
| `POST /api/products/internal/reset` *(hidden)* | `@Hidden` - absent from the doc entirely, still callable |

## springdoc configuration (`application.yaml`)

```yaml
springdoc:
  api-docs:
    path: /v3/api-docs
  swagger-ui:
    path: /swagger-ui.html
    tags-sorter: alpha
    operations-sorter: method
    display-request-duration: true
```

- **`api-docs.path`** — where the raw OpenAPI JSON is served. Moving it off the
  `/v3/api-docs` default (e.g. behind an internal-only prefix) is a common way to keep
  the machine-readable document away from casual discovery without fully disabling it.
- **`swagger-ui.path`** — where the interactive UI is served; independent of
  `api-docs.path`, since the UI is just a static page that then calls the JSON endpoint.
- **`tags-sorter: alpha`** — groups in Swagger UI (here, just `Products`) list
  alphabetically instead of in declaration order.
- **`operations-sorter: method`** — within a tag, operations are ordered by HTTP
  method (`GET` before `POST`, etc.) instead of by the order they were declared in the
  controller.
- **`display-request-duration: true`** — Swagger UI's "Try it out" shows how long the
  call actually took. `GET /api/products/slow`'s random 200-800 ms delay exists
  specifically to make this setting visible instead of always reading ~0 ms.
- **`api-docs.enabled` / `swagger-ui.enabled`** — not set here (both default to `true`);
  see "Hiding the whole document in production" below for how `application-prod.yaml`
  flips them off. These are the profile-wide, all-or-nothing switches - contrast with
  `@Hidden`/`@Parameter(hidden = true)` above, which hide one operation or parameter
  while the document (and every other endpoint) stays fully served.

## `@ParameterObject`: flattening a request DTO into query parameters

`GET /api/products` takes pagination as one object parameter in code, but the OpenAPI
document (and Swagger UI) shows two independent query parameters, `page` and `size`:

```java
@GetMapping
public ApiResult<List<ProductResponse>> list(
        @Valid @ParameterObject ProductPageRequest query, ...) { ... }
```

```java
@Schema(name = "ProductPageRequest", description = "Pagination request, flattened into query parameters.")
public record ProductPageRequest(
        @Schema(description = "Page number, starting at 1.", example = "1", defaultValue = "1", minimum = "1")
                @Min(1) Integer page,
        @Schema(description = "Page size.", example = "20", defaultValue = "20", minimum = "1", maximum = "100")
                @Min(1) @Max(100) Integer size) { ... }
```

Real captured `/v3/api-docs` output for this operation - note there is no
`ProductPageRequest` object parameter, just two scalars, each carrying the
`@Schema`'s own `description`/`example`/`defaultValue`:

```json
{
  "name": "page",
  "in": "query",
  "description": "Page number, starting at 1.",
  "required": false,
  "schema": { "type": "integer", "format": "int32", "default": 1, "example": 1, "minimum": 1 }
},
{
  "name": "size",
  "in": "query",
  "description": "Page size.",
  "required": false,
  "schema": { "type": "integer", "format": "int32", "default": 20, "example": 20, "minimum": 1, "maximum": 100 }
}
```

`@Valid` on the parameter object makes the constraints real: `?page=0` or `?size=101` is a
`422 VALIDATION_FAILED` problem with `errors[].field` = `page`/`size`, and `?page=abc` is a
`400 MALFORMED_REQUEST` (`INVALID_TYPE`) - never a silent default or an empty page.

Without `@ParameterObject`, springdoc would either reject `ProductPageRequest` as an
unsupported "complex" query parameter or document it as a single opaque object - the
annotation is what tells springdoc "treat every accessor on this type as its own
`@Parameter`". This is the same mechanism the original project used for Spring Data's
`Pageable` (via springdoc's `pageable-converter`); here it is applied to a plain
project-owned record instead, so no `spring-data-commons` dependency is needed just to
document a page/size pair.

## Hiding something from the doc, two ways

**`@Parameter(hidden = true)`** hides one parameter while the endpoint still accepts
it. `GET /api/products` reads an optional `X-Internal-Client` header meant for
service-to-service callers - it is functional, but a public API consumer reading the
docs never learns it exists:

```java
@Parameter(hidden = true) @RequestHeader(value = "X-Internal-Client", required = false)
        String internalClient
```

Confirmed for real: `/v3/api-docs` lists exactly two parameters for this operation
(`page`, `size`) - `X-Internal-Client` never appears - while a request that actually
sends the header still returns `200 OK`.

**`@Hidden`** hides an entire operation. `POST /api/products/internal/reset` (a
test/demo utility that restores the seed data) carries `@Hidden` at the method level:

```java
@Hidden
@Operation(summary = "Reset the in-memory catalog", ...)
@PostMapping("/internal/reset")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void reset() { ... }
```

Confirmed for real: the path `/api/products/internal/reset` is **absent** from
`/v3/api-docs`'s `paths` object and never appears in Swagger UI, but
`curl -X POST http://localhost:8086/api/products/internal/reset` still returns
`204 No Content` - hiding documentation is not the
same thing as disabling a route.

This is a different axis from `springdoc.api-docs.enabled=false` in
`application-prod.yaml` (see below): that switch is profile-wide and turns off the
*entire* document and UI; `@Hidden`/`@Parameter(hidden = true)` are per-operation and
per-parameter, and only affect the doc - the route keeps working either way. A fourth,
unused-here variant is `@Schema(hidden = true)`, which hides one *property* of a
request/response body from its schema the same way `@Parameter(hidden = true)` hides
a parameter.

## Request/response examples and schemas

`ProductRequest`/`ProductResponse` carry a class-level `@Schema(example = "...")`
(the whole-object example Swagger UI shows first) plus a per-field `@Schema` on every
component. Real captured schema for `ProductRequest.sku` - `@NotBlank` contributes
`minLength`, `@Size(max = 64)` contributes `maxLength`, the rest comes from `@Schema`:

```json
{
  "type": "string",
  "description": "Stock keeping unit. Unique across products; a repeat returns 409.",
  "example": "SKU-0042",
  "maxLength": 64,
  "minLength": 0
}
```

`POST /api/products` additionally documents its request body with two named
`@ExampleObject` variants instead of one:

```java
examples = {
    @ExampleObject(name = "valid", summary = "A product that will be created", value = "..."),
    @ExampleObject(name = "invalid", summary = "Fails validation, returns 422", value = "...")
}
```

Both are replayed against the live endpoint by
`documentedRequestExamplesProduceDocumentedStatuses()`: the "valid" example must
produce `201`, and "invalid" must produce a status that the operation actually documents
(`422`, generated from `@ApiErrorCodes`; see below). A `@ExampleObject` that no longer matches what the
controller does is a test failure, not a stale screenshot.

## Success responses: `{data, meta}`

Every successful response is a `{data, meta}` envelope (`ApiResult<T>`); `meta`
(`ResponseMeta`) carries pagination on lists and at most one notice (below), and is absent when
it has nothing to say. Pages start at 1, in the `page` request parameter and in
`meta.page`:

```http
GET /api/products/1
```

```json
{ "data": { "id": 1, "sku": "SKU-0001", "name": "...", "price": 99.90, "stock": 10 } }
```

```http
GET /api/products?page=1&size=2
```

```json
{
  "data": [ { "id": 1, "...": "..." }, { "id": 2, "...": "..." } ],
  "meta": { "page": 1, "size": 2, "totalItems": 3, "totalPages": 2 }
}
```

There is no `success` flag and no `message`: the HTTP status already says whether the call
worked, and a message written for people belongs in an error (`title`/`detail`), not in
every success. A page past the last one is `200` with `data: []` and the real totals.

### `meta.notice`: one message the client cannot know on its own

Sometimes a call succeeds but there is something worth telling the user that the client could
not work out itself. Creating a product with fewer than 5 units in stock is still a `201`, with
a warning in `meta.notice`:

```http
POST /api/products
{"sku": "SKU-0042", "name": "Mechanical Keyboard", "price": 1499.90, "stock": 2}
```

```json
{
  "data": { "id": 4, "sku": "SKU-0042", "name": "Mechanical Keyboard", "price": 1499.90, "stock": 2 },
  "meta": {
    "notice": {
      "code": "STOCK_LOW",
      "level": "WARNING",
      "message": "Only 2 units of SKU-0042 are in stock.",
      "field": "stock"
    }
  }
}
```

| Member | |
|---|---|
| `code` | Required and stable; the client may use it as an i18n key. Comes from the `NoticeCode` catalogue |
| `level` | `INFO`, `WARNING` or `SUCCESS` |
| `message` | Default text for people |
| `field` | Optional; path of the field the message is about |

Rules:

- **At most one notice per response.** If several apply, the server sends the most important
  one (`WARNING` before `INFO`); anything else the client needs belongs in `data`.
- **Not for errors.** A failure is a 4xx/5xx problem, never a `200` with a warning.
- **Not for text the client can write itself.** "Product created" is the client's own UI
  text - the `201` already says it. That is why there is no `message` on every success.

springdoc generates a distinct schema per generic instantiation actually used, e.g.
`ApiResultProductResponse` for `ApiResult<ProductResponse>`, so the documented response
body always matches the real envelope - there is no hand-maintained wrapper schema to drift.
The class is called `ApiResult`, not `ApiResponse`, because Swagger's `@ApiResponse`
annotation has that simple name and importing both does not compile.

## Errors: RFC 9457 problems

Every error - thrown by a service, by validation, or by Spring MVC itself (unknown route,
wrong method, wrong media type) - is one problem (`application/problem+json`), built in
`GlobalExceptionHandler` from the `ErrorCode` catalogue:

```json
{
  "type": "urn:swagger-openapi-docs:problem:product-not-found",
  "title": "Product not found",
  "status": 404,
  "detail": "No product with id 999",
  "instance": "/api/products/999",
  "code": "PRODUCT_NOT_FOUND",
  "traceId": "3f6c2a1e-8b4d-4f7a-9c2e-1d5b6a7c8e90"
}
```

Invalid fields add `errors[]`, one entry per field with a code from a small fixed set
(`REQUIRED`, `TOO_LONG`, `TOO_SHORT`, `OUT_OF_RANGE`, `INVALID_FORMAT`, `INVALID_TYPE`):

```json
{
  "type": "urn:swagger-openapi-docs:problem:validation-failed",
  "title": "Validation failed",
  "status": 422,
  "detail": "One or more fields are invalid",
  "instance": "/api/products",
  "code": "VALIDATION_FAILED",
  "traceId": "...",
  "errors": [
    { "field": "price", "code": "OUT_OF_RANGE", "message": "must be greater than 0" },
    { "field": "sku", "code": "REQUIRED", "message": "must not be blank" }
  ]
}
```

- `type`, `title`, `status`, `detail`, `instance` are RFC 9457's members; `code`, `traceId`
  and `errors` are extension members.
- **Stable vs. for people:** clients branch on `code` (or `type`, its URN form) and
  `errors[].code`; `title`, `detail` and `message` may be reworded at any time.
- **`traceId`** is the request id: the incoming `X-Request-Id` header if it matches
  `[A-Za-z0-9._-]{1,64}`, otherwise a new UUID (an unsafe value is never echoed). It is also
  returned as the `X-Request-Id` response header and put in the logging MDC, so a user's
  error report leads straight to the log lines.
- A `500` never carries the exception's message - only the catalogue text and the `traceId`.

| Status | `code` | When |
|---|---|---|
| 400 | `MALFORMED_REQUEST` | Body is not valid JSON, or a value / parameter has the wrong type |
| 404 | `PRODUCT_NOT_FOUND` | No product with that id |
| 404 | `RESOURCE_NOT_FOUND` | No such endpoint |
| 405 | `METHOD_NOT_ALLOWED` | The endpoint does not support the method (`Allow` header kept) |
| 406 | `NOT_ACCEPTABLE` | The response cannot be produced in the requested format |
| 409 | `SKU_TAKEN` | A product with that SKU already exists |
| 413 | `CONTENT_TOO_LARGE` | An upload above `spring.servlet.multipart.max-file-size` |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Body is not `application/json` |
| 422 | `VALIDATION_FAILED` | Bean Validation failed (body or query parameters); see `errors[]` |
| 500 | `INTERNAL_ERROR` | Anything unexpected |
| 503 | `SERVICE_UNAVAILABLE` | E.g. an async request timed out |

400 vs. 422: a request that cannot even be read (broken JSON, `"price": "cheap"`,
`?page=abc`, a query string Tomcat cannot decode such as `?x=%zz`) is `400`; a well-formed
request whose values break the rules is `422`.

Errors that never reach a controller - an exception in a filter, `sendError()` from the
container - are forwarded by the servlet container to `/error`. Spring Boot's default answer
there is `{"timestamp": ..., "status": ..., "error": ..., "path": ...}`; `ProblemErrorController`
replaces it, so those errors are problems with a `code` and `traceId` too.

## Error codes drive the documentation

Hand-written `@ApiResponse(responseCode = "404", description = "...")` annotations drift:
nobody updates them when the handler changes. Here controllers only name the codes an
operation can return:

```java
@ApiResponse(responseCode = "201", description = "Created")
@ApiErrorCodes({ErrorCode.VALIDATION_FAILED, ErrorCode.SKU_TAKEN})
@PostMapping
public ApiResult<ProductResponse> create(@Valid @RequestBody ProductRequest request) { ... }
```

`ErrorResponsesCustomizer` (a springdoc `OperationCustomizer`) adds `MALFORMED_REQUEST` and
`INTERNAL_ERROR` to every operation and writes one response per status, with the
`ProblemResponse` schema and one named example per code, all taken from `ErrorCode`:

```json
"409": {
  "description": "SKU_TAKEN: SKU already exists",
  "content": {
    "application/problem+json": {
      "schema": { "$ref": "#/components/schemas/ProblemResponse" },
      "examples": {
        "SKU_TAKEN": {
          "summary": "SKU already exists",
          "value": { "type": "urn:swagger-openapi-docs:problem:sku-taken", "title": "SKU already exists",
                     "status": 409, "code": "SKU_TAKEN", "...": "..." }
        }
      }
    }
  }
}
```

`ProblemResponse` is a record that exists only for the document (responses are built as
Spring's `ProblemDetail`); `OpenApiConfig` registers its schema because no controller
method returns it. `documentedErrorExamplesMatchRealResponses()` then calls the real
endpoints and checks that the `type`/`title`/`status`/`code` of each real error equal the
documented example for that status - the error documentation is tested, not trusted.

## Hiding the whole document in production

```yaml
# application-prod.yaml
springdoc:
  api-docs:
    enabled: false
  swagger-ui:
    enabled: false
```

```yaml
# application-test.yaml
springdoc:
  api-docs:
    enabled: true
  swagger-ui:
    enabled: true
```

With no profile active (or `test`), both endpoints work normally. With `prod` active,
both `GET /v3/api-docs` and `GET /swagger-ui.html` return `404` - confirmed by
`SwaggerDisabledInProdTest` - while every `/api/products/**` endpoint keeps working
exactly as before. The `404` is a `RESOURCE_NOT_FOUND` problem like any other: Spring throws
`NoResourceFoundException` for a disabled/unmapped route, and because `GlobalExceptionHandler`
extends `ResponseEntityExceptionHandler`, Spring MVC's own exceptions are handled there first
with their real status - they never reach the `Exception` catch-all, which would turn them
into a `500`.

## Tests

```bash
./mvnw test
```

35 tests:

- `OpenApiDocsTest` (10) — every documented path/schema/response-code is real; the two
  named request-body examples produce their documented statuses; the two hidden things
  (`@Hidden` operation, `@Parameter(hidden = true)` header) are absent from the doc
  while remaining callable; the documented `page`/`size` query parameters are actually
  accepted; error responses come from the catalogue, the `ProblemResponse` schema is
  documented, and documented error examples match real responses
- `ProductEnvelopeTest` (8) — `{data, meta}` shape, 1-based pages, defaults, a page past the
  end, `page`/`size` validation, `meta.notice` on a low-stock create and none otherwise
- `ErrorResponsesTest` (12) — every problem member for a 404, 409, 422 with `errors[]`,
  400 for broken JSON, wrong parameter types and an undecodable query string, framework
  errors (404/405/413/415) as problems, the `/error` path as a problem, no leaked message on
  500, unsafe `X-Request-Id` replaced
- `ErrorCodeCatalogTest` (2) — every code has a title, a detail, an error status and a
  `urn:` type
- `SwaggerDisabledInProdTest` (2) — `prod` profile turns off both `/v3/api-docs` and
  `/swagger-ui.html`
- `SwaggerOpenapiDocsApplicationTests` (1) — context loads

All except `ErrorCodeCatalogTest` run against a real server via `RestTestClient`.

## Deliberate simplifications

- **No persistence.** `ProductRepository` is an in-memory `ConcurrentHashMap`, seeded
  with three products on startup (and by `/internal/reset`) - the point of this module
  is the documentation layer, not a real data store.
- **No auth enforcement.** `OpenApiConfig` documents a `bearerAuth` security scheme for
  reference, but no endpoint here actually requires it.
- **No i18n.** `ErrorCode` titles/details are plain English strings, not resolved through a
  `MessageSource`/locale - the `validation` demo shows that part.
