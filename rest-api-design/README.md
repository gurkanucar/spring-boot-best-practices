<title>REST API Design Best Practices</title>

# REST API Design Best Practices

A small Student/Course/Enrollment API that exists to show REST design conventions, not
to be a real backend. Controllers and DTOs are the point; storage is an in-memory
`ConcurrentHashMap` (no database, no service layer), so restarting the app resets
everything.

Spring Boot 4.1.1 · Java 25 · no persistence

## Running it

```bash
./mvnw spring-boot:run
```

Swagger UI (live docs generated from the code): http://localhost:8080/swagger-ui.html
Raw OpenAPI spec: http://localhost:8080/v3/api-docs

## The domain

**Student** ↔ **Course** is many-to-many, modeled through **Enrollment** — a resource
in its own right, not a hidden join table. Enrollment has no `PUT`/`PATCH`/`DELETE`:
once created it only moves through `complete`/`drop` actions. Not every relationship
needs full CRUD; one with its own lifecycle deserves resource status instead.

| Resource | Fields |
|---|---|
| Student | `fullName`, `email` (unique), `phoneNumber` (optional), `status` |
| Course | `title`, `description` (optional), `capacity`, `status`: `DRAFT` → `PUBLISHED` → `ARCHIVED` |
| Enrollment | `studentId`, `courseId`, `status`: `ACTIVE` → `COMPLETED` / `DROPPED` |

## Endpoints

| Method & path | Purpose |
|---|---|
| `POST /api/v1/students` | Create |
| `GET /api/v1/students` | Paginated, sortable list |
| `GET /api/v1/students/{id}` | Fetch one; sets `ETag` |
| `PUT /api/v1/students/{id}` | Full replace; requires `If-Match` |
| `PATCH /api/v1/students/{id}` | Partial update (`application/json`); requires `If-Match` |
| `DELETE /api/v1/students/{id}` | Remove (blocked by any enrollment history) |
| `GET /api/v1/students/{id}/courses` | Relationship view: this student's courses |
| `GET /api/v2/students/{id}` | Versioning demo — see below |
| `POST /api/v1/courses` | Create (starts `DRAFT`) |
| `GET /api/v1/courses` | Paginated, filterable (`status`), sortable list |
| `GET /api/v1/courses/{id}` | Fetch one; sets `ETag` |
| `PUT /api/v1/courses/{id}` | Full replace (title/description/capacity only — see below); requires `If-Match` |
| `PATCH /api/v1/courses/{id}` | Partial update, `application/json` (null = keep); requires `If-Match` |
| `PATCH /api/v1/courses/{id}` | JSON Merge Patch, `application/merge-patch+json` (null = clear); requires `If-Match` |
| `DELETE /api/v1/courses/{id}` | Remove (blocked by any enrollment history) |
| `POST /api/v1/courses/{id}/publish` | Action: `DRAFT` → `PUBLISHED` |
| `POST /api/v1/courses/{id}/archive` | Action: `PUBLISHED` → `ARCHIVED` |
| `GET /api/v1/courses/{id}/students` | Relationship view: students enrolled in this course |
| `POST /api/v1/enrollments` | Create = enroll (body: `studentId`, `courseId`) |
| `GET /api/v1/enrollments` | Paginated, filterable (`studentId`, `courseId`, `status`) |
| `GET /api/v1/enrollments/{id}` | Fetch one |
| `POST /api/v1/enrollments/{id}/complete` | Action: `ACTIVE` → `COMPLETED` |
| `POST /api/v1/enrollments/{id}/drop` | Action: `ACTIVE` → `DROPPED` |

## Error format

Every error is one RFC 9457 `ProblemDetail` with three extra members:

```json
{
  "title": "Conflict",
  "status": 409,
  "detail": "Course is not accepting enrollments: status is DRAFT, must be PUBLISHED",
  "instance": "/api/v1/enrollments",
  "code": "COURSE_NOT_PUBLISHED",
  "traceId": "3f2c9a4e-6b1d-4c8e-9a51-0d7e2b6f4c11",
  "errors": []
}
```

- `code` - stable, from the catalogue below. Clients branch on it.
- `traceId` - the request's id: the `X-Request-Id` the client sent (if it is 1-64 characters of
  `A-Z a-z 0-9 . _ -`), otherwise a new UUID. `RequestIdFilter` returns it in the
  `X-Request-Id` header of every response, success or error, and puts it on every log line of
  the request (`logging.pattern.correlation`). A user reports the id; support finds the log.
  An unsafe incoming id is replaced, not echoed, so it cannot inject headers or log lines.
- `errors[]` - one entry per field for validation failures (`400`), empty otherwise.

Errors Spring MVC raises before any controller runs (unknown path, wrong method, wrong
`Content-Type`, unreadable JSON) get the same members: `handleExceptionInternal` adds a code
from the status. An unexpected exception is a `500 INTERNAL_ERROR` with a generic `detail`;
the stack trace goes to the log under the same `traceId`.

## Error codes

`code` is the contract: a client branches on it, not on `detail` (text for people, may change) or
on the status alone (`409` has seven reasons here). `ErrorCode` is the one place they are
defined, and `ErrorCodeCatalogTest` fails if this table and the enum drift apart, if a code is
never referenced by the code that raises errors, or if the code picked for a Spring MVC error
has a different status than the response.

| Code | Status | When |
|---|---|---|
| `VALIDATION_FAILED` | 400 | Bean Validation failed; `errors[]` lists the fields |
| `MALFORMED_REQUEST` | 400 | The body is missing or not valid JSON, or a value cannot be converted to its type (`?page=abc`, `/courses/abc`, `?status=FOO`, `"capacity": "ten"` in an `application/json` PATCH) |
| `INVALID_PARAMETER` | 400 | A well-formed value the endpoint does not accept: `page` < 0, `size` outside 1-100, an unknown `sortBy`, a malformed `If-Match` |
| `STUDENT_NOT_FOUND` | 404 | No student with that id |
| `COURSE_NOT_FOUND` | 404 | No course with that id |
| `ENROLLMENT_NOT_FOUND` | 404 | No enrollment with that id |
| `RESOURCE_NOT_FOUND` | 404 | No endpoint at that path |
| `METHOD_NOT_ALLOWED` | 405 | The path exists, the method does not |
| `NOT_ACCEPTABLE` | 406 | The `Accept` header asks for a type the API cannot produce |
| `CONTENT_TOO_LARGE` | 413 | A multipart upload over `spring.servlet.multipart.max-file-size` |
| `UNSUPPORTED_MEDIA_TYPE` | 415 | The `Content-Type` is not accepted by that endpoint |
| `EMAIL_TAKEN` | 409 | Another student already has that email |
| `COURSE_NOT_PUBLISHED` | 409 | Enrolling in a course that is not `PUBLISHED` |
| `COURSE_FULL` | 409 | Enrolling in a course at capacity |
| `ALREADY_ENROLLED` | 409 | The student already has an `ACTIVE` enrollment in that course |
| `ENROLLMENT_NOT_ACTIVE` | 409 | `complete`/`drop` on an enrollment that is not `ACTIVE` |
| `INVALID_STATUS_TRANSITION` | 409 | `publish` not from `DRAFT`, or `archive` not from `PUBLISHED` |
| `HAS_ENROLLMENT_HISTORY` | 409 | Deleting a student or course that has enrollments |
| `PRECONDITION_FAILED` | 412 | `If-Match` does not match the current version |
| `PRECONDITION_REQUIRED` | 428 | `If-Match` is missing on PUT/PATCH |
| `INTERNAL_ERROR` | 500 | A bug; the details are in the log under the `traceId`, not in the response |
| `SERVICE_UNAVAILABLE` | 503 | An async request timed out |

## Business rules → 409

- Student `email` must be unique.
- Enrolling requires the course to be `PUBLISHED`, not already at `capacity`, and the
  student not already `ACTIVE`-enrolled in it.
- `complete`/`drop` require the enrollment to currently be `ACTIVE`.
- `publish` only works from `DRAFT`; `archive` only works from `PUBLISHED`.
- Students and courses with any enrollment history (active, completed, or dropped) cannot be deleted; relationship views and history keep valid references.

## Partial updates with PATCH

Courses accept two kinds of `PATCH`, chosen by `Content-Type`. Both require `If-Match` and
check the result with the same constraints as `PUT`, so a blank title or a capacity below 1 is
a `400`.

| Member in the body | `application/json` | `application/merge-patch+json` |
|---|---|---|
| absent | keep | keep |
| `null` | **keep** | **clear** |
| a value | set | set |

**`application/json`** binds the body to `PatchCourseRequest` / `PatchStudentRequest`. A DTO
cannot tell an absent member from a `null` one (both arrive as `null`), so `null` has to mean
"keep" - and there is no way to clear a field except a full `PUT`.

**JSON Merge Patch** ([RFC 7396](https://www.rfc-editor.org/rfc/rfc7396)) is the standard way to
say "clear this field": `null` removes the value.

```http
PATCH /api/v1/courses/1
Content-Type: application/merge-patch+json
If-Match: "0"

{ "description": null, "capacity": 30 }
```

The title stays, the description is cleared, the capacity becomes 30. The controller reads
the body as a `JsonNode`, and `CourseMergePatch` turns each member into
`Optional<Optional<T>>`: empty = absent, `Optional.of(Optional.empty())` = `null`, otherwise the
value. It also reports, as `400 VALIDATION_FAILED` with `errors[]`:

| Body | `field` | `code` |
|---|---|---|
| not a JSON object (`[]`, `"x"`) | `""` | `Object` |
| `{"titel": "..."}` | `titel` | `Unknown` |
| `{"status": "PUBLISHED"}` | `status` | `ReadOnly` (use `/publish`, `/archive`) |
| `{"capacity": "ten"}` | `capacity` | `Type` (the `application/json` PATCH answers `MALFORMED_REQUEST` instead: Jackson fails before any field-level check) |
| `{"capacity": null}` | `capacity` | `NotNull` (a course always has a capacity) |
| `{"title": null}` | `title` | `NotBlank` (from `PUT`'s constraints) |

One trap worth knowing: `member.map(v -> v.orElse(null)).orElse(current)` looks right but
keeps the old value on `null`, because `Optional.map` turns a `null` result into "absent".
`CourseMergePatch.merge` spells it out.

Students only take `application/json`; their status can be patched, a course's status changes
only through `/publish` and `/archive`.

## Optimistic concurrency (ETag / If-Match)

`GET` on Student/Course sets a strong `ETag: "<version>"`. `PUT`/`PATCH` require
`If-Match`:

- Missing → `428 Precondition Required`.
- Present but stale → `412 Precondition Failed`.
- Present and current → succeeds, `version` increments, new `ETag` comes back.

The stores recheck the expected version while holding the same lock used for the
write. Two updates using the same version cannot both succeed. Student email
uniqueness is also checked inside that lock. This is an in-process guarantee for
the demo; persistent storage should enforce it with database concurrency controls.

Enrollment creation and parent deletion share an in-process lock so a new enrollment
cannot appear between the deletion guard and removal of its student or course.

`DELETE` and every Enrollment action skip this on purpose — overwriting someone's
concurrent edit is the problem this solves; deleting a resource you have a stale
reference to is a smaller one, and requiring `If-Match` everywhere would bury the
lesson under repetition.

Also deliberate: `Course`'s `PUT` body has no `status` field. State-machine transitions
go through `/publish` and `/archive` only — not every attribute should be freely
replaceable through a full update.

## Versioning

URI-based (`/api/v1/...`). `GET /api/v2/students/{id}` shows a breaking response-shape
change — `fullName` split into `firstName`/`lastName` (a naive split on the first
space, fine for a demo) — served alongside v1 against the exact same stored data.
Versioning is a contract decision, not a duplicated backend.

## Pagination and sorting

`?page=0&size=20&sortBy=title&sortDir=asc`, plus `status` filtering on Course/Enrollment
and `studentId`/`courseId` on Enrollment. Response shape:
`{ content, page, size, totalElements, totalPages }`.

`page` must be non-negative and `size` must be between 1 and 100. Out-of-range pages
return empty content; large offsets are calculated without integer overflow.

Deliberately **not** `?sort=field,dir` as a single value: Spring's default `List<String>`
binding splits a request parameter on commas, so a single `sort=title,asc` silently
becomes two list elements (`"title"`, `"asc"`) instead of one — a real bug this project
hit and fixed by using two separate params instead of fighting the converter. Only
single-field sort is supported; multi-field sort would need either repeated `sortBy`
params or a custom binder, and wasn't worth the complexity here.

## What's deliberately out of scope

No database (in-memory `ConcurrentHashMap` only — restart clears everything), no
service layer (business rules live in controllers/stores directly), no
authentication, no HATEOAS, no i18n (plain English messages, unlike the sibling
`validation/` project).
