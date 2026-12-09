# modular-monolith-lookup

A modular monolith with [Spring Modulith](https://spring.io/projects/spring-modulith): one deployable,
split into modules whose boundaries are checked by a test. The main module is **lookup** - reference
lists such as cities and districts, edited by administrators - and **orders** consumes it only
through its public API.

Spring Boot 4.1, Java 25, Spring Modulith 2.1, Spring Data JPA, H2. PostgreSQL (Testcontainers) only
for the lock tests.

## Running

```bash
./mvnw spring-boot:run
```

Starts on `http://localhost:8080` with an in-memory H2 database and two lookups already filled in:
`cities` (istanbul, ankara, izmir) and `districts` (a child lookup of `cities`). `requests.http` has
ready-to-run requests.

## Endpoint catalog

| Method & path | Purpose |
|---|---|
| `POST /api/lookups` | Create a lookup: `code`, `name`, optional `parentCode`, `attributes` (schema) |
| `GET /api/lookups?q=&page=&size=` | List, search name or code |
| `GET /api/lookups/{code}` | One lookup with its item count |
| `PUT /api/lookups/{code}` | Change the name and attribute schema (checked against every item) |
| `DELETE /api/lookups/{code}` | Only without items and child lookups (`409` otherwise) |
| `POST /api/lookups/{code}/items` | Create an item: `value`, `label`, `parentValue`, `sortOrder`, `attributes` |
| `GET /api/lookups/{code}/items?parent=&active=&q=&page=&size=` | List items, filtered and searched |
| `GET /api/lookups/{code}/items/{value}` | One item |
| `PUT /api/lookups/{code}/items/{value}` | Replace label, parent, order and attributes (the value never changes) |
| `POST /api/lookups/{code}/items/{value}/activate` / `deactivate` | Items are never deleted |
| `POST /api/orders` | Place an order: `customerName`, `city`, optional `district` (lookup values) |
| `GET /api/orders?page=&size=` | Newest first |
| `GET /api/orders/{id}` | One order |

Pages start at 1 (at most 100,000), `size` is 1-100. Errors are RFC 9457 problems with `code` and `errors[]`:

```json
{
  "status": 400,
  "title": "Bad Request",
  "detail": "The request did not pass validation",
  "instance": "/api/orders",
  "code": "VALIDATION_FAILED",
  "errors": [ { "field": "district", "code": "WRONG_PARENT", "message": "Not a district of izmir" } ]
}
```

## What a modular monolith is, and when to choose it

One application, one deployment, one database - but the code is cut into modules the way it would be
cut into services: each module owns its data and exposes a small API, and other modules may use
nothing else. You get most of what microservices promise for the code (clear ownership, changes that
stay inside one module, modules testable alone) without what they cost at runtime (network calls,
distributed transactions, separate deployments, eventual consistency between your own data).

Choose it when one team or a few teams work on one product, the domain is still moving and boundaries
may shift, and nothing forces separate scaling or deployment. A well-cut module is also the cheapest
way to a service later: its API already is the contract. It is the wrong choice when parts really
must scale, deploy or fail independently, or are owned by teams that should not share a release.

The catch: in one codebase nothing stops `orders` from calling `lookup`'s repository directly, and
after a year the modules are a ball of mud. Spring Modulith turns the boundaries into a failing test.

## Modules and the rules Modulith enforces

```text
com.gucardev.modularmonolithlookup
  shared/          ErrorCode, ApiException, FieldProblem, GlobalExceptionHandler, PageResponse, Clock
  lookup/          LookupCatalog, LookupInfo, LookupItemInfo     <- the module's API
    internal/      entities, repositories, services, DemoData    <- hidden from other modules
    web/           LookupController
  orders/          (package-info only)
    internal/      Order, OrderService, ...
    web/           OrderController
```

- Every top-level package under the application class is a module. Its **base package is its API**;
  sub-packages (`internal`, `web`) are hidden from other modules even when their classes are `public`
  (they have to be `public` so `lookup.web` can call `lookup.internal`).
- `@ApplicationModule(allowedDependencies = ...)` in each `package-info.java` lists what a module may
  depend on: `lookup` → `shared`; `orders` → `lookup`, `shared`; `shared` → nothing.
- `shared` is declared with `@Modulithic(sharedModules = "shared")`, so it is part of every module's
  test context.
- `ModularityTests` calls `ApplicationModules.of(...).verify()`: dependency cycles between modules, a
  dependency that is not allowed, or a reference into another module's internals fail the build. It
  also writes module canvases and a component diagram to `target/spring-modulith-docs`.

What it reports when `OrderService` gets a field of type `LookupItemService`:

```text
org.springframework.modulith.core.Violations:
- Module 'orders' depends on non-exposed type com.gucardev.modularmonolithlookup.lookup.internal.LookupItemService within module 'lookup'!
Field <com.gucardev.modularmonolithlookup.orders.internal.OrderService.shortcut> has type <com.gucardev.modularmonolithlookup.lookup.internal.LookupItemService> in (OrderService.java:0)
```

Two more boundary choices, not enforced by Modulith but part of the design:

- **No foreign keys across modules.** `orders` stores the city's `value` (and its label), not a
  reference to `lookup_item.id`. A module's tables are its own; others refer to its data by a stable
  key.
- **Snapshots.** An order keeps the label the city had when it was placed. Renaming "Izmir" later does
  not rewrite old orders, and deactivating it only stops new orders from choosing it.

`OrdersModuleTest` starts `orders` alone with `@ApplicationModuleTest`: the lookup module is not in the
context at all, and `LookupCatalog` is a small fake. If `orders` used anything else from `lookup`, this
test would not start.

## The lookup model

| | Rules |
|---|---|
| Lookup `code` | `[a-z][a-z0-9-]{1,39}`, unique, never changes (it is in URLs and in other modules' data) |
| `parentCode` | Optional; must exist; set at creation and never changed; at most 3 levels |
| `attributes` | Schema of typed attributes: `name`, `label`, `type` (`TEXT`, `NUMBER`, `BOOLEAN`, `DATE`), `required`; stored as JSON text |
| Item `value` | Unique within the lookup, never changes, 1-100 characters, none of `/ \ ; % ? #` or control characters (it is a URL path segment) |
| `parentValue` | Required exactly when the lookup has a parent lookup, and must be an item of it |
| `attributes` | Checked against the schema: types, real dates, required ones, unknown names refused |
| Delete | Items are never deleted, only deactivated (old records still point at them). A lookup can be deleted only while it has no items and no child lookup |

**Schema changes** are checked against every item before anything is written. Values of removed
attributes are dropped; values of an attribute whose type changed to `TEXT` are converted (`35` →
`"35"`); everything else must already fit. An item whose values come out the same - say the attributes were only
reordered - is not rewritten, so its `updatedAt` stays. One item that does not fit and nothing changes:

```json
{
  "status": 422,
  "code": "SCHEMA_DOES_NOT_FIT",
  "errors": [ { "field": "attributes.region", "code": "ITEMS_DO_NOT_FIT", "message": "3 items do not fit the new definition" } ]
}
```

Field rules live in the services, not in Bean Validation annotations on the request bodies, so every
caller - the REST API, `DemoData`, another module - gets the same checks.

## Locks: shared and exclusive

Several writes touch the same lookup row. Without locks a schema change could check the items while
a new item is being written, and commit a schema that item does not fit.

| Operation | Lock on the lookup row | Why |
|---|---|---|
| Create, update, activate or deactivate an item | **shared** (`PESSIMISTIC_READ` → `FOR SHARE`) | Item writes do not block each other, but they wait for a schema change and then see the new schema |
| Change the schema | **exclusive** (`PESSIMISTIC_WRITE` → `FOR UPDATE`) | Waits for open item writes, then checks every item including theirs |
| Delete a lookup | **exclusive** | Waits for an item or child lookup being created, then sees it and refuses (`409`) |
| Create a child lookup | **shared** on the parent | A delete of the parent waits for it |
| Two updates of the same item at once | shared (both run) | `@Version` on the item: the second `UPDATE ... WHERE version = ?` matches no row, and the request gets `409 CONCURRENT_MODIFICATION` instead of overwriting the first |
| Two items with the same value at once | none needed | Both pass the "exists?" check; the unique constraint `uk_lookup_item_value` stops the second at `saveAndFlush`, and only that constraint is turned into `409` - any other violation stays a `500` |

`LookupLockTest` shows each line with two threads: the first holds its transaction open while the
second runs, and the test checks whether the second finished before the first committed. Two item
writes do; a schema change after an item write does not, and then fails with `422` because it saw the
item.

**Why these tests run on PostgreSQL.** H2 has no shared row lock: Hibernate's H2 dialect renders
`PESSIMISTIC_READ` as `FOR UPDATE`. The same item write produces

```sql
-- H2
select ... from lookup l1_0 where l1_0.code=? for update
-- PostgreSQL
select ... from lookup l1_0 where l1_0.code=? for share of l1_0
```

so on H2 item writes would wait for each other and the "side by side" test would fail. The lock tests
use Testcontainers (`postgres:17-alpine`) and are skipped when Docker is not running
(`@Testcontainers(disabledWithoutDocker = true)`); everything else runs on H2.

## The clock

No code calls `Instant.now()`. A `Clock` bean (in `shared`) is injected wherever "now" is needed, and
`createdAt` / `updatedAt` come from it. Tests replace it with `MutableClock`, which only moves when the
test says so, so "newest first", "updatedAt is two hours after createdAt" and "the label at order time"
are exact assertions instead of sleeps. The real clock ticks in microseconds - what the database
stores - so the timestamp returned on create is the same one read back later.

## Tests

```bash
./mvnw test
```

| Test | What it shows |
|---|---|
| `ModularityTests` | Module boundaries (`verify()`), and the generated documentation |
| `LookupServiceTest` | Code and attribute rules, depth limit, schema conversion to `TEXT`, `422` on a schema that does not fit, delete refused, timestamps from the clock |
| `LookupItemServiceTest` | Attribute types, `parentValue` rules, URL-safe values, duplicate `409`, deactivation, ordering, case-insensitive search with a literal `%` |
| `LookupApiTest` | The REST API: status codes, problem shape, 1-based pages, `size` limit |
| `LookupLockTest` | Shared vs exclusive locks with two threads, and the search queries, on PostgreSQL (needs Docker) |
| `ErrorMappingTest` | A lost `@Version` race is `409`, a huge page `400`, every Spring MVC status gets a code of that status |
| `OrdersModuleTest` | `orders` alone with a fake `LookupCatalog` |
| `OrderSnapshotTest` | The whole app: label snapshot survives a rename, orders newest first |

## Deliberate simplifications

- **A lookup's parent cannot change.** That is what makes cycles impossible without a check; moving a
  lookup under another parent would also need every item's `parentValue` re-checked.
- **Search is `lower(...) LIKE`.** No accent or Turkish `I/ı` folding, and no index that serves a
  `contains` search; a large list would want a search column or full-text search.
- **Updates replace the whole item or schema** (`PUT`); there is no partial update.
- **No events between modules.** `orders` reads the catalog synchronously. When a module must react to
  another's changes, Spring Modulith's application events (with the event publication registry) are the
  next step.
- **No security.** The lookup API is an admin API; in a real application it is behind a role.
