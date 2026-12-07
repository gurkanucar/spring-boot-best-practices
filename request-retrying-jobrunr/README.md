# Retrying calls to external APIs with JobRunr OSS

Spring Boot 4.1, Java 25, JobRunr **9.1.0 OSS**, H2.

Integrated services are sometimes down, slow or rate limiting. Instead of calling them inside the HTTP
request and failing the user, every external call becomes an **outbound request**: a database row with
its payload (any object, stored as JSON), executed by a JobRunr job that retries with exponential
backoff. JobRunr owns attempts, backoff, job storage and the dashboard. The code decides only **whether**
an error is worth retrying and **what happens next**.

The demo has three external APIs with their own client, timeouts and retry count, chained by an order:

```text
POST /api/orders → order PAYMENT_PENDING
  payment.capture           (payment API, 8 retries)   → order PAID
  shipping.create-shipment  (shipping API, 5 retries)  → order SHIPPED
  sms.send                  (sms API, 3 retries)       → customerNotified = true
```

Adding another API or operation is one client class and one `OutboundCall` bean; the retry machinery
does not change.

## Run

```bash
./mvnw spring-boot:run          # Windows: .\mvnw.cmd spring-boot:run
```

- API: `http://localhost:8080`
- JobRunr dashboard: `http://localhost:8000` (every attempt, its exception, the next retry time; jobs
  are labelled with their call type)
- H2 console: `http://localhost:8080/h2-console`, JDBC URL `jdbc:h2:file:./data/retrydb`, user `sa`

The three APIs are faked inside the same application (`fakeapi/`). Script their next answers, then
place an order:

```bash
curl -X PUT localhost:8080/fake/payment/script  -H "Content-Type: application/json" -d '["UNAVAILABLE"]'
curl -X PUT localhost:8080/fake/shipping/script -H "Content-Type: application/json" -d '["TIMEOUT"]'
curl -X PUT localhost:8080/fake/sms/script      -H "Content-Type: application/json" -d '["TOO_MANY_REQUESTS"]'

curl -X POST localhost:8080/api/orders -H "Content-Type: application/json" \
  -d '{"customerName":"Alice","phoneNumber":"+905550000000","address":"Main St 1","amount":49.90}'
# 202 {"orderId":1,"status":"PAYMENT_PENDING","outboundRequests":[{"type":"payment.capture","status":"PENDING",...}]}

curl localhost:8080/api/orders/1        # about 30 seconds later
# {"status":"SHIPPED","paymentId":"PAY-...","trackingNumber":"TRK-...","customerNotified":true,
#  "outboundRequests":[{"type":"payment.capture","status":"SUCCEEDED","attempts":2,"maxRetries":8,...},
#                      {"type":"shipping.create-shipment","status":"SUCCEEDED","attempts":2,...},
#                      {"type":"sms.send","status":"SUCCEEDED","attempts":2,...}]}

curl localhost:8080/fake/shipping/script
# {"remainingScript":[],"processed":{"<idempotency-key>":"TRK-..."}}   one shipment despite the timeout
```

Outcomes: `OK`, `SERVER_ERROR` (500), `UNAVAILABLE` (503), `TOO_MANY_REQUESTS` (429),
`TIMEOUT` (processes the request, then answers after the client's read timeout), `BAD_REQUEST` (400).
An empty script means every call is `OK`. `GET /api/outbound-requests` lists all requests.

More to try:

- payment `["BAD_REQUEST"]` → order `PAYMENT_FAILED` after one attempt, job `FAILED` without retries,
  no shipment is created.
- sms `["SERVER_ERROR","SERVER_ERROR","SERVER_ERROR","SERVER_ERROR"]` → the SMS request gives up after
  4 attempts (~40 s), the order stays `SHIPPED` with `customerNotified: false`.

## Flow

```text
OrderService.placeOrder()
    save order, outboundRequests.submit(capturePayment, payload, "order:<id>")
OutboundRequestService.submit(call, payload, reference)
    unique (type, reference)? existing → return it      ← submitting twice is a no-op
    save row: payload JSON, idempotency key, maxRetries = call.maxRetries()
    OutboundJobScheduler.schedule()  job id from "outbound:<requestId>", withAmountOfRetries(maxRetries)
job OutboundJobs.execute(requestId, jobContext)
    OutboundRequestExecutor.execute(requestId)
        SUCCEEDED already? → republish completion only (no API call)
        attempts++ → call.execute(payload, idempotencyKey)
            ok                         → SUCCEEDED, result JSON, publish OutboundRequestCompleted
            timeout/IO, 408/429/5xx    → ExternalCallException(retryable)
            other 4xx                  → ExternalCallException(not retryable)
    OutboundJobs decides:
        not retryable            → FAILED + event, throw DoNotRetryException   job FAILED, no retry
        retryable, retries left  → rethrow                                     JobRunr retries after backoff
        retryable, last attempt  → FAILED + event, rethrow                     job FAILED
OrderWorkflow @EventListener(OutboundRequestCompleted)
    payment ok → order PAID, submit shipping    | failed → PAYMENT_FAILED
    shipping ok → order SHIPPED, submit sms     | failed → SHIPPING_FAILED
    sms ok → customerNotified                   | failed → log only
```

## Files

```text
outbound/                     generic and reusable, no JobRunr imports, knows no API
  OutboundCall<P, R>          one external operation: type, payload/result class, maxRetries, execute()
  OutboundCalls               registry of all OutboundCall beans by type
  OutboundRequest             entity: type, reference, payload/result JSON, idempotency key, status, attempts
  OutboundRequestService      submit() (idempotent), queries
  OutboundRequestExecutor     one attempt; publishes OutboundRequestCompleted
  OutboundRequestCompleted    event for business code to take the next step
  ExternalCallException       the one decision that matters: retryable or not
jobrunr/                      everything JobRunr
  OutboundJobScheduler        the only JobScheduler caller: fixed job id, per-call retries, label
  OutboundJobs                the one job for every API: the retry policy
  DoNotRetryException         JobRunrException with doNotRetry = true
integration/                  one sub-package per external API
  IntegrationsProperties      integrations.<api>.base-url / connect-timeout / read-timeout / retries
  IntegrationClientsConfig    one RestClient bean per API
  RestClients                 shared timeouts and error classification for every client
  payment/  PaymentClient   + CapturePaymentCall    "payment.capture"
  shipping/ ShippingClient  + CreateShipmentCall    "shipping.create-shipment"
  sms/      SmsClient       + SendSmsCall           "sms.send"
order/                        the business flow
  Order, OrderRepository, OrderService, OrderController
  OrderWorkflow               listens to completions, moves the order, submits the next call
fakeapi/
  FakeApiController           scripted fake payment/shipping/sms APIs with idempotency-key handling
```

**Client vs. call.** `PaymentClient` is a plain HTTP client that can also be used synchronously, and it
never retries. `CapturePaymentCall` makes one of its operations a retryable outbound call. An API with
three operations has one client and three calls.

## Adding an API

1. Add `integrations.<api>` to `application.yaml` and a field to `IntegrationsProperties`.
2. Add a `RestClient` bean in `IntegrationClientsConfig` via `RestClients.create(...)`.
3. Write the client. Wrap each call in `RestClients.call(api, ...)` and send the idempotency key.
4. Write an `OutboundCall<Request, Response>` bean with a stable `type()`.
5. `outboundRequests.submit(call, payload, reference)` where you need it, and listen to
   `OutboundRequestCompleted` if something should happen afterwards.

## Design decisions

### The job carries an id, the payload lives in our table

JobRunr can take objects as job arguments; it serializes them to JSON into its own job table. This demo
does not, because:

- **Pending jobs survive code changes.** A job argument is deserialized into the class as it exists
  when the job runs. Rename a field and every waiting retry fails. Here the payload is plain JSON in
  our row, read with the same `JsonMapper` as everything else.
- **JobRunr deletes job history** (`delete-succeeded-jobs-after`, `permanently-delete-deleted-jobs-after`).
  Our table keeps what was sent, the result, the attempts and the last error for as long as you need.
- **Business queries.** "Which payment calls failed today?" or "what did we send for order 42?" is a SQL
  query on `outbound_request`, not a parse of JobRunr's JSON.
- **Deduplication.** `(type, reference)` is unique, so asking twice for the same call for the same
  order is a no-op, even from two threads.
- **Sensitive data** sits in a table you control (encrypt, mask, purge) instead of in job JSON that the
  dashboard shows.

For a small internal job with a stable argument, passing the object directly is fine.

### Retryable vs. not retryable

| Failure                                         | Retry? | Why                                       |
|-------------------------------------------------|--------|-------------------------------------------|
| Connect/read timeout, connection reset          | yes    | network or API was briefly unhealthy      |
| `5xx`, `408 Request Timeout`, `429 Too Many`    | yes    | API-side, temporary                       |
| `400`, `401`, `403`, `404`, `422`, other `4xx`  | no     | the same request fails the same way again |
| any other exception (bug, database hiccup)      | yes    | may be fixed by the time of the retry     |

All clients share `RestClients`, so they classify the same way. It catches the parent
`RestClientException`, not only `ResourceAccessException`: with `SimpleClientHttpRequestFactory`, a read
timeout that hits while the body is read arrives as a plain `RestClientException`.

A non-retryable error is rethrown as `DoNotRetryException`, a `JobRunrException` with
`doNotRetry = true`; JobRunr's `RetryFilter` then skips the retry.

### Retries per API

`OutboundJobScheduler` sets `JobBuilder.withAmountOfRetries(maxRetries)` per job, from
`integrations.<api>.retries`, and the same number is stored on the row. The backoff seed is global
(`jobrunr.jobs.retry-back-off-time-seed`, retry N waits seed^N seconds):

| API      | Retries | Waits (seed 3)                       | Total     |
|----------|---------|--------------------------------------|-----------|
| payment  | 8       | 3, 9, 27, 81, 243, 729, 2187, 6561 s | ~2.7 h    |
| shipping | 5       | 3, 9, 27, 81, 243 s                  | ~6 min    |
| sms      | 3       | 3, 9, 27 s                           | ~40 s     |

### Knowing that the last retry failed

JobRunr has `JobServerFilter.onFailedAfterRetries()`, but in OSS job filters are created with `new`,
not as Spring beans, so they cannot reach the database (filter beans are a Pro feature). Instead the
job compares `jobContext.amountOfFailures()` with the request's `maxRetries`: when they are equal, this
run is the last one, and the request is marked `FAILED` before rethrowing.

### Chaining: events, not JobRunr continuations

When a request completes, the executor publishes `OutboundRequestCompleted` synchronously, inside the
job. `OrderWorkflow` listens, moves the order and submits the next call. The `outbound/` package knows
nothing about orders, and job chaining (`continueWith`) would be a Pro feature anyway.

If a listener throws, the job fails and is retried. The retry sees `SUCCEEDED`, does **not** call the API
again, and only republishes the event. So listeners must be idempotent: order transitions apply only
from the expected state, and `submit` is unique per `(type, reference)`.

### Idempotency key: a retry must not repeat the side effect

A timeout does not mean the request failed. The API may have charged the card and only the answer was
lost (`TIMEOUT` in the fake APIs does exactly this). Every attempt of a request sends the same
`Idempotency-Key` (stored on the row), and the API returns the first result for a repeated key. If an
API has no idempotency support, ask for it, or look the request up on the API side (for example by
order number) before creating it again.

### No transaction around the HTTP call, and always timeouts

The executor saves before and after the call in separate short transactions; a slow API never holds a
database connection or lock. Without a read timeout a hung API blocks a JobRunr worker forever and the
job never fails, so it is never retried.

## JobRunr OSS limits

The OSS edition has no cap on the number of jobs, retries or servers. Retries, per-job retry counts,
exponential backoff, `doNotRetry`, persistent storage, several application instances and the dashboard
are all OSS. What you give up compared to Pro, and what this demo does instead:

| Pro feature                              | Without it                                                     |
|------------------------------------------|----------------------------------------------------------------|
| Job filters as Spring beans              | last-attempt check in the job via `JobContext`                 |
| Job chaining (`continueWith`), batches   | `OutboundRequestCompleted` event + `OrderWorkflow`             |
| Rate limiters / mutexes per resource     | none: see "Deliberately left out"                              |
| Priority queues, server tags             | all calls share `worker-count` workers                         |
| Enqueue inside the Spring transaction    | crash window between save and enqueue: see below               |
| Dashboard authentication beyond basic    | `jobrunr.dashboard.username` / `password` (basic auth)         |
| Database fault tolerance                 | the background server stops after repeated storage errors      |

Throughput limits come from the storage (JobRunr polls the database), not from the license. Use
PostgreSQL or similar in production, not H2.

## Deliberately left out

- **Per-API rate limiting / concurrency.** OSS has no "at most 5 concurrent SMS calls". All 4 workers
  can hit one API at once. Bound it in the client with a Resilience4j `RateLimiter` or `Bulkhead` (see
  `resillience4j/` in this repo); the job retries the rejection like any other retryable error.
- **`Retry-After`, jitter, a backoff cap.** JobRunr's `RetryFilter` uses a fixed `seed^N` backoff. Write a
  custom `ElectStateFilter` (a subclass of `RetryFilter`) and set it with `@Job(jobFilters = ...)`; that
  works in OSS because it needs no beans.
- **Circuit breaker.** When an API is down for an hour, every job still burns its attempts. A circuit
  breaker in front of the client can fail fast instead.
- **Crash window between save and enqueue.** `submit` commits the row, then stores the job. A crash
  between the two leaves a `PENDING` request without a job. Submitting again re-schedules it; a periodic
  "re-schedule PENDING requests older than N minutes" job or a transactional outbox closes it fully.
- **Compensation.** `SHIPPING_FAILED` happens after the payment was captured; a real flow refunds or
  alerts a human.
- **Manual retry API.** A `FAILED` job can be requeued from the dashboard. It already has all its
  failures in its history, so it gets one more attempt, not a fresh set of retries.
- **Authentication and validation.** Protect the dashboard and the fake APIs before exposing them.

## Tests

```bash
./mvnw test
```

- `ExternalCallClassificationTest`: `MockRestServiceServer` checks that every status, a timeout and an
  unreadable body map to the right `retryable` value, and that the idempotency key is sent.
- `OrderFlowTest`: real JobRunr workers and H2 storage, the three clients mocked, 2 retries with a
  1-second backoff seed. Each API retries its own transient failure and the order ends `SHIPPED`; a
  `422` from payment fails the order after one call with no shipment; an SMS that always fails gives up
  after 3 attempts while the order stays `SHIPPED`. Takes about a minute.
