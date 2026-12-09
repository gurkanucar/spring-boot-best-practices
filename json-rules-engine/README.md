# json-rules-engine

Rules written by users - "customers over 18 in TR, DE or NL who agreed to marketing" - stored as JSON and
evaluated against records, safely. The rule language is a subset of [JsonLogic](https://jsonlogic.com/);
the engine is small and written here, so every safety measure is visible.

Spring Boot 4.1, Java 25, Jackson 3. No database. JMH for the benchmark.

## Running

```bash
./mvnw spring-boot:run
```

`requests.http` has ready-to-run requests.

## Endpoint catalog

| Method & path | Body | Response |
|---|---|---|
| `POST /api/rule-validations` | `{rule, schema?}` | `200 {valid, errors[], warnings[]}` - always 200, `valid` says whether the rule can be used |
| `POST /api/rule-evaluations` | `{rule, data, schema?}` | `200 {result, matches, warnings[]}`; `422 RULE_INVALID` or `422 EVALUATION_FAILED` |
| `POST /api/rule-evaluations/batch` | `{rule, records[], schema?}` | `200 {total, matched, failed, results[], warnings[]}`; `422 RULE_INVALID` or `422 BATCH_TOO_LARGE` |

A missing or `null` `rule` is `400 VALIDATION_FAILED`. Errors are RFC 9457 problems with a `code`; a rule's problems carry a JSON Pointer into the rule:

```json
{
  "status": 422,
  "title": "Unprocessable Content",
  "detail": "2 error(s) in the rule",
  "code": "RULE_INVALID",
  "errors": [
    { "severity": "ERROR", "path": "/and/0/==", "code": "ARITY", "message": "'==' takes 2 argument(s), not 1" },
    { "severity": "ERROR", "path": "/and/1", "code": "UNKNOWN_OPERATOR", "message": "Unknown operator 'between'" }
  ]
}
```

`/and/0/==` is "the argument list of the `==` that is the first argument of `and`" - a UI can highlight
exactly that part of the rule.

## What JsonLogic is

A rule is JSON: an object with one key is an operator call, its value the arguments.

```json
{"and": [
  {">=": [{"var": "customer.age"}, 18]},
  {"in": [{"var": "customer.country"}, ["TR", "DE", "NL"]]}
]}
```

`{"var": "customer.age"}` reads the data; everything else is an operator or a constant. Because a rule is
data, it can be stored in a column, edited in an admin screen, sent to another service, and evaluated the
same way everywhere - without letting users run code. Values follow JavaScript, as JsonLogic does:

| | |
|---|---|
| Falsy | `0`, `""`, `[]`, `null`, `false` (and NaN); everything else, including `"0"` and `{}`, is truthy |
| `==` / `!=` | JavaScript loose equality: `1 == "1"`, `0 == false`; `===` / `!==` do not coerce |
| `<` `<=` `>` `>=` | Two strings compare as text (`"10" < "9"`), anything else as numbers; with three arguments `<` and `<=` mean "between" |
| `and` / `or` | Return the deciding value, not a boolean (`{"or": [0, "a"]}` is `"a"`); later arguments are not evaluated |
| Missing data | `{"var": "a.b.c"}` on `{"a": 1}` is `null`; `{"var": ["a", 0]}` gives a default - only when `a` is missing, not when it is `null` |
| Numbers as text | As JavaScript's `String()`: `1` not `1.0`, `1e+21` and `1e-7` outside [10^-6, 10^21) |
| `in` | Substring of a string or element of a list (`===`); nothing is in `""` |
| `/` and `%` by zero | `null` (JavaScript's `Infinity` and `NaN` do not exist in JSON) |
| `+` and `*` | `parseFloat`, as json-logic-js: `{"+": ["12px", 1]}` is `13`, `{"+": [null, 1]}` is `null` (NaN) |
| `cat` | Joins like `Array.prototype.join`: `{"cat": ["a", null]}` is `"a"` |

Supported operators: `var`, `==`, `!=`, `===`, `!==`, `<`, `<=`, `>`, `>=`, `!`, `!!`, `and`, `or`, `if`,
`in`, `+`, `-`, `*`, `/`, `%`, `min`, `max`, `cat`, `map`, `filter`, `some`, `all`, `none`. Inside the
second argument of `map`, `filter`, `some`, `all` and `none` the data is the current element:

```json
{"some": [{"var": "orders"}, {">=": [{"var": "total"}, 250]}]}
```

## Compile once, evaluate many

`RuleEngine.compile` checks the whole rule - every operator exists and gets the right number of arguments,
the limits below, the schema - and builds an immutable tree of nodes. `CompiledRule.evaluate` only walks
that tree. A rule stored once and evaluated for 10 000 customers is compiled once; the batch endpoint
compiles once per request. All the checking (and all the error reporting) happens before the first record is
touched: a rule cannot fail halfway through a batch because of a typo.

The benchmark measures the difference (see below).

## Limits, and why each exists

A rule comes from a user, so it is untrusted input that the server will execute. Every way a rule can grow
has a limit (`rules.*` in `application.yaml`):

| Limit | Default | Why | When exceeded |
|---|---|---|---|
| `max-rule-length` | 100 000 | Characters of the rule's strings, keys and operator names: a 50 MB string literal is one node | `TOO_LONG` (rule invalid) |
| `max-nodes` | 2 000 | Operators, arrays and constants: compile time and memory grow with them | `TOO_LARGE` |
| `max-depth` | 32 | Nesting: compiling and evaluating are recursive; a rule nested 100 000 levels deep would overflow the stack (`LimitsTest` shows the `StackOverflowError` with the check removed) | `TOO_DEEP` |
| `max-evaluation-steps` | 100 000 | Work of one evaluation: operator calls, iteration steps, the size of every list and string the rule builds or turns into text, the length of every string `in` searches, and the size of the result. A few nodes can do a lot - `filter` over 40 000 elements, `cat` of a long value with itself | `STEP_LIMIT` for that record |
| `max-batch-size` | 1 000 | Records per batch request | `422 BATCH_TOO_LARGE` |
| `max-body-size` | 1 MB | The request body, counted while it is read (`BodySizeFilter`, ported from the `validation` demo): `max-batch-size` is checked only after the body is parsed, so on its own it does not bound memory | `413 CONTENT_TOO_LARGE` |

The depth check comes **before** each descent, and constant objects (`{"a": {"b": ...}}`, not operator calls)
are measured with an explicit stack, so the check itself cannot overflow. Through the API, JSON nested more
than a few hundred levels is refused even earlier, by Jackson's nesting limit (`400 MALFORMED_REQUEST`).

Counting only operator calls would not be enough: `{"cat": [{"var": "s"}, {"var": "s"}]}` is three calls,
but builds a string twice the size of `s`. So the evaluator also charges what costs more than a step:

- a string or list it builds (`cat`, `map`, `filter`, an array in the rule);
- a list turned into text ("1,2,3") - `{"<": [[{"var": "s"}, {"var": "s"}, ...], 0]}` compares a text
  as long as all the copies of `s` together, so that length is charged, before the text is built;
- the haystack `in` searches; the search itself is linear (Knuth-Morris-Pratt), because `String.indexOf`
  can take time proportional to haystack × needle;
- the size of the result: `[{"var": ""}, {"var": ""}, ...]` is a handful of steps, but its JSON repeats the
  whole record each time. `matches` (the batch's `matched` count, the benchmark) skips this charge, since it
  never builds the JSON. The flip side: a rule whose result is a string of more than 100 000 characters fails.

Field paths are read in one pass (`indexOf`, not `split`), both when they are checked against the schema and
when they are read from data, so a `var` path of 100 000 dots costs one pass, not 100 000 times that.

## Schema checks

A schema is optional. With one, a rule is checked against the data it will see:

```json
{
  "rule": {"and": [{">=": [{"var": "customer.age"}, "18"]}, {"in": [{"var": "customer.contry"}, ["TR", "DE"]]}]},
  "schema": {"fields": {"customer.age": "NUMBER", "customer.country": "STRING"}, "allowedOperators": []}
}
```

```json
{
  "valid": false,
  "errors": [ { "severity": "ERROR", "path": "/and/1/in/0", "code": "UNKNOWN_FIELD", "message": "Unknown field 'customer.contry'" } ],
  "warnings": [ { "severity": "WARNING", "path": "/and/0/>=", "code": "TYPE_MISMATCH", "message": "'>=' compares a NUMBER field with a STRING value" } ]
}
```

| Check | Severity | |
|---|---|---|
| `UNKNOWN_FIELD` | error | A `var` path that is not in the schema. Below an `OBJECT` or `ANY` field any path is accepted, below an `ARRAY` an index |
| `OPERATOR_NOT_ALLOWED` | error | `allowedOperators` lists what this kind of rule may use (empty: everything) |
| `TYPE_MISMATCH` | warning | A typed field compared with a constant of another type: `"18"` works in JsonLogic (it coerces), but is usually a mistake |
| `DYNAMIC_FIELD` | warning | `{"var": {"cat": [...]}}`: the path is computed, so it cannot be checked |

Inside `map`/`filter`/`some`/`all`/`none` logic `var` reads the element, so those paths are not checked
against the record's schema.

## Batch semantics

The rule is compiled once; an invalid rule fails the whole request. Then each record is evaluated on its
own: a record that runs out of steps gets an `error`, the others still get their `result`:

```json
{
  "total": 3, "matched": 1, "failed": 1,
  "results": [
    { "index": 0, "result": true, "matches": true },
    { "index": 1, "error": { "code": "STEP_LIMIT", "message": "The rule did more than 100000 steps of work on this record" } },
    { "index": 2, "result": false, "matches": false }
  ],
  "warnings": []
}
```

The step budget is per record, so one huge record cannot use up the budget of the others.

## Benchmark (JMH)

`RulesBenchmark` measures, for three realistic rules: compiling only, evaluating a compiled rule, and
compiling for every record. JMH (rather than a timing loop) handles warm-up, the JIT, dead-code elimination
and a separate JVM fork - a hand-written loop measures mostly the first of those.

```bash
./mvnw test -Dgroups=benchmark -Dexcluded.test.groups= -Dbenchmark=true
```

In IntelliJ: run `RulesBenchmarkRunnerTest` with `-Dbenchmark=true` in the VM options. Results are printed
and written to `target/jmh-rules.json`. It takes about a minute.

**Why two switches.** The runner is tagged `benchmark`, and the pom tells surefire to exclude that tag - so
`./mvnw test` never runs it. But an IDE runs tests with its own launcher and ignores surefire's
configuration: "run all tests in this package" would start a one-minute benchmark. So the runner also needs
`-Dbenchmark=true` (`@EnabledIfSystemProperty`). And it is named `...Test`: surefire only picks up classes
named `*Test`, `*Tests`, `Test*` or `*TestCase`; with a name like `RulesBenchmarkRunner` the documented
command silently runs nothing.

One run on a laptop (average time per operation; the shape matters, not the numbers):

| | ELIGIBILITY | DISCOUNT_TIERS | ORDER_HISTORY |
|---|---|---|---|
| `compileOnly` | 1.3 µs | 1.2 µs | 0.7 µs |
| `evaluateCompiled` | 0.8 µs | 0.7 µs | 0.8 µs |
| `compileAndEvaluate` | 2.3 µs | 2.1 µs | 1.7 µs |

With 3 measurement iterations the error bars are wide (up to ± the score itself on a busy laptop); for numbers
to compare, raise `@Measurement` and `@Fork` in `RulesBenchmark`.

Compiling costs about as much as evaluating, or more, so compiling for every record roughly doubles the cost
per record or worse. `evaluateCompiled` includes converting the record from a Jackson tree into plain values;
how much of the time that is, this benchmark does not measure - a `fromJson`-only benchmark would. `BenchmarkScenariosTest` - a normal test
- checks that every scenario's rule compiles and decides its sample records correctly, so the benchmark
never measures a broken rule.

## Tests

```bash
./mvnw test
```

| Test | What it shows |
|---|---|
| `ValuesTest` | JsonLogic truthiness, `==` vs `===`, comparison, number and text conversion |
| `OperatorsTest` | Every operator, mostly with JsonLogic's own examples |
| `LimitsTest` | JSON Pointer paths of problems, each limit, no stack overflow at 100 000 levels, the step budget counting built values, text, searched strings and the result; linear string search and field paths |
| `SchemaTest` | Unknown fields, allowed operators, type-mismatch and computed-path warnings, element scope in iterations |
| `RulesApiTest` | The HTTP contract, batch semantics, deep JSON refused by Jackson |
| `BenchmarkScenariosTest` | The benchmark's rules are correct |

## Deliberate simplifications

- **A subset of JsonLogic.** No `missing`, `missing_some`, `reduce`, `merge`, `substr`, `log`; adding one is
  an `Operator` constant and a case in `Operations`.
- **Numbers are doubles**, as in JavaScript: `0.1 + 0.2` is `0.30000000000000004`. Money rules would want
  decimals.
- **Rules are not stored.** A real application keeps the rule (and its compiled form, in a cache keyed by the
  rule's version) next to whatever it decides.
- **No timeout.** The step budget bounds the work instead, which - unlike a wall-clock timeout - gives the
  same answer on a slow machine and under load.
