# bandgap

A payment gateway: it takes a card payment from a merchant, asks the bank to authorize it, and lets
the merchant look the payment up later. It is built from Checkout.com's
[Java template](https://github.com/cko-recruitment/) for their engineering assessment.

## Run it

You need Docker. Java isn't needed, because the gateway is built and run in a container.

| | Payments in memory | Payments in Postgres |
|---|---|---|
| Start everything | `make memory` | `make postgres` |
| Stop everything | `make stop` | `make stop`, which keeps the payments |
| Start from scratch | `make memory` | `make wipe`, then `make postgres` |

You can go from one to the other without stopping anything first. The first start takes a few minutes.

The API is on port 8090, with Swagger UI at <http://localhost:8090/swagger-ui/index.html>.
A dashboard is on <http://localhost:3000>.

`make` alone lists every command, such as `make sql` to look inside the database, and `make crash` to
kill the gateway and start it again.

<details>
<summary>Without <code>make</code></summary>

| | |
|---|---|
| In memory | `docker compose --profile app up -d --wait` |
| In Postgres | `docker compose --profile postgres up -d --wait` |
| Stop | `docker compose --profile app --profile postgres down` |
| Stop, and delete the payments | The same, with `--volumes` |

Stop one before you start the other, because both use port 8090. These take the gateway from
[Docker Hub](https://hub.docker.com/r/thiagolcmelo/bandgap). Add `--build` to build it from this folder.

</details>

### Run the gateway from the sources

`make dev` starts everything except the gateway: the bank simulator, Postgres and the dashboard. Leave
it running while you work:

```bash
make dev
```

Then start the gateway, with payments in memory:

```bash
./gradlew bootRun
```

Or with payments in Postgres:

```bash
PERSISTENCE_STORE=postgres ./gradlew bootRun
```

Stop it with Ctrl+C before you start the other. Gradle downloads Java 17 if it is missing. From an
editor, run `PaymentGatewayApplication` instead. The default is one line in
[`application.properties`](src/main/resources/application.properties):

```properties
persistence.store=in-memory
```

`make stop` stops the rest. `make crash` and `make logs` are for the gateway in Docker. To kill this one
as a crash would:

```bash
kill -9 $(lsof -ti tcp:8090 -sTCP:LISTEN)
```

The gateway creates its own tables when it starts. A database tool can connect to the database
`gateway` on `localhost:5433`, with the user `gateway` and the password `local-only`.

### Outside your own computer

The database password and the fingerprint secret in this repository are public. With that secret, and a
copy of the database, someone could find card numbers by trying them, so the gateway logs a warning
while it is in use. Set these environment variables instead. No code or file changes:

| Variable | Value |
|---|---|
| `PERSISTENCE_STORE` | `postgres` |
| `SPRING_DATASOURCE_URL` | Such as `jdbc:postgresql://db.internal:5432/gateway` |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | From your secrets manager |
| `IDEMPOTENCY_FINGERPRINT_SECRET` | From your secrets manager. Make it once with `openssl rand -base64 32` |

A secrets manager, such as AWS Secrets Manager, Vault or a Kubernetes Secret, keeps the values, and the
platform that runs the container passes them in as environment variables. Every instance needs the same
fingerprint secret. If it changes, a repeat of an earlier payment gets a `422`.

## Try it

The simulator decides by the last digit of the card number.

**Authorized** (odd digit):

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

`201`, and the `Location` header says where to find the payment:

```json
{"amount":100,"cardNumberLastFour":8877,"currency":"GBP","expiryMonth":4,"expiryYear":2030,"id":"<uuid>","status":"Authorized"}
```

**Look it up**, with the `id` from that answer. It returns `200` and the same body:

```bash
curl -i localhost:8090/payment/<id>
```

**Declined** (even digit). It returns `201` with `"status":"Declined"`:

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248878","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

**Rejected**, with every problem at once. The bank is never asked:

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"123","expiryMonth":4,"expiryYear":2030,"currency":"BRL","amount":100,"cvv":"123"}'
```

`400`:

```json
{"status":"Rejected","message":"The payment request is invalid","errors":[{"field":"cardNumber","message":"Card number must be 14 to 19 digits"},{"field":"currency","message":"Unsupported currency"}]}
```

**Bank unavailable** (ends in 0). It returns `502` with `{"message":"Bank unavailable"}`, and nobody
was charged:

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248870","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

**Unknown.** Freeze the bank, so that it never answers. The payment then takes 10 seconds:

```bash
make pause-bank
```

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

```bash
make resume-bank
```

`504`, with an `id` to look up later:

```json
{"id":"<uuid>","message":"The payment outcome is unknown and the card may have been charged"}
```

**Pay twice, charge once.** Run this two times. Both answers have the same `id`:

```bash
curl -i localhost:8090/payment -H 'Idempotency-Key: order-1001' -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

The simulator counts the requests it gets, so you can see that the repeat never reached it:

```bash
curl -s localhost:2525/imposters/8080 | grep numberOfRequests
```

The same key with another amount is refused with `422`:

```bash
curl -i localhost:8090/payment -H 'Idempotency-Key: order-1001' -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":999,"cvv":"123"}'
```

### See it in the database

With payments in Postgres, `make sql` opens a prompt. These queries only read.

**The latest payments.** After each request, its payment is on top. A repeat with the same key adds
none:

```sql
SELECT created_at, id, state, last_four, amount, currency FROM payments ORDER BY created_at DESC LIMIT 20;
```

**The story of the latest payment.** No rows means that it is still `PENDING`:

```sql
SELECT from_state, to_state, reason, actor, created_at FROM payment_transitions
WHERE payment_id = (SELECT id FROM payments ORDER BY created_at DESC LIMIT 1) ORDER BY position;
```

**How many payments ended in each state:**

```sql
SELECT state, count(*) AS payments FROM payments GROUP BY state ORDER BY payments DESC;
```

**Which payment each `Idempotency-Key` belongs to:**

```sql
SELECT k.idempotency_key, k.payment_id, p.state FROM idempotency_keys k
LEFT JOIN payments p ON p.id = k.payment_id ORDER BY k.created_at DESC LIMIT 20;
```

**How long the bank took,** slowest first. Freeze the bank to see 10 seconds here:

```sql
SELECT p.id, p.state, t.created_at - p.created_at AS bank_took FROM payments p
JOIN payment_transitions t ON t.payment_id = p.id AND t.position = 0 ORDER BY bank_took DESC LIMIT 20;
```

**Payments that need a look,** because the shopper may have been charged and we don't know. One that is
`PENDING` for over a minute lost its gateway on the way:

```sql
SELECT id, state, now() - created_at AS age FROM payments WHERE state = 'UNKNOWN'
OR (state = 'PENDING' AND created_at < now() - interval '1 minute') ORDER BY created_at;
```

## How it works

The same in pictures, one page per question: [the design in diagrams](docs/design/README.md).

The rules live in the middle and know nothing about HTTP, Spring or storage. Everything around them
can be replaced.

```mermaid
flowchart LR
  M[Merchant] --> C[controller<br/>validates the request]
  C --> A[application.service<br/>claims the key, saves, asks the bank]
  A --> D[domain<br/>Payment and its rules]
  A -.->|port| B[infrastructure<br/>bank client] --> Bank[(Bank)]
  A -.->|port| S[infrastructure<br/>storage, in memory or Postgres]
```

| Package | Holds |
|---|---|
| `domain.aggregate` | `Payment`, the aggregate root, with its states and history |
| `domain.valueobject` | `Money`, `CardDetails`, `ExpiryDate` and the rest |
| `domain.repository` | The repository interface |
| `application.service` | One application service per use case |
| `application.port` | What the services need from outside, such as the acquiring bank |
| `infrastructure` | Adapters behind the ports and repositories |
| `configuration` | Which implementation is used for each |
| `controller`, `model`, `service`, `repository`, `exception` | The template's packages: the HTTP layer |

To read the core alone, start with `ProcessPaymentService` and `IdempotentPaymentService`. Their
tests need no Spring and no web server.

### What the merchant is told

The question is always whether the shopper could have been charged:

| What happened | State | `POST /payment` | `GET /payment/{id}`         |
|---|---|---|-----------------------------|
| The bank said yes or no | `Authorized` or `Declined` | `201` | `200`                       |
| The request is invalid, or the card expired | Nothing is stored | `400` |                             |
| Not charged: never reached the bank, `503` or `4xx` | `Failed` | `502` | `404`                       |
| Maybe charged: no answer, connection lost, other `5xx`, unreadable reply | `Unknown` | `504` with the `id` | `200` with the same warning |
| The bank answered, but we couldn't save it | Stays `Pending`. With Postgres, `Unknown` after a minute or so | `504` with the `id` | `200` with the same warning |

If the bank was never reached, the gateway tries once more, because nothing was sent. It never
repeats a payment that the bank might have seen. [More on unknown outcomes](docs/decisions/0004-unknown-outcomes-and-retries.md).

### Repeating a payment with an `Idempotency-Key`

The key is optional. Without one, two identical requests are two payments.

| The first request with this key | A repeat gets |
|---|---|
| Was authorized or declined | The same `201`, body and `Location` |
| Has an unknown outcome | The same `504` and `id` |
| Failed, so nobody was charged | The same `502`. To try again, use a new key |
| Is still in progress | `409` with the `id`. Try again shortly, or look the payment up |
| Was for a different payment | `422` |
| Was rejected, or failed before the bank was asked with a `500` | A fresh attempt, as the key was not used up |

[More on idempotency](docs/decisions/0005-idempotency.md).

### The request

| Field | Example |
|---|---|
| `cardNumber` | `"2222405343248877"` |
| `expiryMonth`, `expiryYear` | `4`, `2030` |
| `currency` | `"GBP"`, `"USD"` or `"EUR"` |
| `amount` | `100` (minor units) |
| `cvv` | `"123"` |

Numbers must be JSON numbers, not text. `card_number`, `expiry_month` and `expiry_year` are accepted
too. A body that can't be read is also `Rejected`, with an empty `errors` list.

`cardNumberLastFour` is a number, as in the template, so a card ending `0012` returns `12`. Pad it
to four digits with leading zeros when displaying it.

Every other error has a `message` too: `404`, `405`, `415`, and `500` for anything unexpected.

### Card data

The full card number and the CVV go to the bank and nowhere else. They are never stored, and errors
are logged without their messages, because those can quote a card number.

### Logs

The dashboard has the gateway's log in its last row. Paste a payment's `id` into the box at the top to
read only that payment's story.

Loki keeps the log, and Alloy brings it there from a file, so the gateway works the same without them.
With `./gradlew bootRun` that file is `logs/gateway.log`, one JSON object per line, and it can also be read
without the dashboard:

```
grep <payment id> logs/gateway.log
```

### Metrics

`GET /actuator/prometheus` shows what happens to payments:

| Metric | Counts |
|---|---|
| `payments_started_total` | Payments saved before asking the bank |
| `payments_at_the_bank` | Payments waiting for the bank right now |
| `payments_finished_total` | Payments by `state`: `AUTHORIZED`, `DECLINED`, `FAILED` or `UNKNOWN` |
| `payments_repeated_total` | Requests with a used key, by `answer`: `SAME_OUTCOME`, `STILL_IN_PROGRESS` or `DIFFERENT_DETAILS` |
| `payments_outcome_not_saved_total` | The bank answered, but we couldn't save it |
| `payments_rejected_total` | What was wrong with refused requests, by `field` (`request` if we could not read it) |
| `payments_given_up_total` | Stuck payments that were moved to `UNKNOWN` |
| `payments_stuck` | Payments `PENDING` for over a minute, with Postgres only |
| `payments_stuck_oldest_age_seconds` | How long the oldest of those has been `PENDING` |
| `payments_storage_seconds` | How long each storage `operation` takes, with Postgres only |
| `http_client_requests_seconds` | How long the bank takes to answer |

Watch `UNKNOWN` and the outcomes not saved: each one may be a charge the merchant doesn't know about.

### See it on a dashboard

Prometheus collects those numbers and Grafana draws them. Open <http://localhost:3000>. There is no
login, and only this machine can reach it. Payments show up within about 10 seconds, and the totals
in the first row count from when the gateway last started.

To see an unknown outcome, freeze the bank, send the **Authorized** payment from
[Try it](#try-it) and wait 10 seconds for its `504`:

```bash
make pause-bank
```

"Unknown outcomes" turns red, and the **Golden signals** row (traffic, errors, latency and
saturation, over the last minute) shows what that did to merchants. Then let the bank answer again:

```bash
make resume-bank
```

**Needs a person** should show zeros. A stuck payment is one that is still `PENDING` after a minute: the
gateway probably stopped while the bank had it. To see one, run the gateway with Postgres, freeze the
bank, send a payment, kill the gateway before the `504` and start it again. Within a minute and a half, a
job moves the payment to `UNKNOWN`: "Given up on" shows 1, and a repeat with the same key gets a `504` with
the `id` instead of a `409`. "Stuck payments" is red only until then, a few seconds or not at all. If it
stays red, the job is failing.

**Pressure** shows where a bottleneck is. Every request holds a thread, so the first panel shows what the
busy threads wait for: the bank, a database connection, or anything else.

**Paths** shows which requests come in and what they get, per path, and what merchants get wrong.

**Postgres** shows how long each storage operation takes, and what the database itself is busy with.

**Logs** shows warnings and errors over time, and the log itself.

For questions the dashboard doesn't answer, open **Explore** in the menu and type a query, such as
payments per outcome in the last five minutes:

```promql
sum by (state) (increase(payments_finished_total[5m]))
```

## Test

```bash
./gradlew check
```

This runs every test and checks the formatting.

- **Acceptance tests** say in plain English what the gateway promises. They are the `.feature` files
  in [`src/test/resources/features`](src/test/resources/features), and run against the whole
  application over HTTP, with a pretend bank.
- **Unit, API and contract tests** cover the details. The storage tests are contracts that any other
  storage must pass too, and the races are tested with many requests at once.
- **ArchUnit** keeps the domain free of Spring and HTTP.
- **The template's own tests** pass unmodified.

To run only the acceptance tests, which leaves a report in `build/reports/acceptance-tests.html`:

```bash
./gradlew test --tests '*AcceptanceTest'
```

## Settings

They are in [`application.properties`](src/main/resources/application.properties). An environment
variable overrides each one, such as `BANK_URL` for `bank.url`.

| Setting | Default | |
|---|---|---|
| `server.port` | `8090` | |
| `persistence.store` | `in-memory` | Or `postgres`, with [its own settings](src/main/resources/persistence-postgres.properties) |
| `bank.url` | `http://localhost:8080` | Java refuses host names with an underscore |
| `bank.connect-timeout` | `2s` | |
| `bank.read-timeout` | `10s` | After this the outcome is `Unknown` |
| `bank.retry-pause` | `200ms` | Before the only retry |

**If every payment returns `502` with `bootRun`**, something else on your machine, such as a local
Kubernetes cluster, may be answering on port 8080. Reach the simulator over IPv6 instead:

```bash
BANK_URL='http://[::1]:8080' ./gradlew bootRun
```

## Known limits

- Nothing resolves an `Unknown` payment: somebody has to ask the bank. With Postgres, a payment left
  `Pending` by a crash or a failed save becomes `Unknown` after a minute or so. The bank is never asked
  again. In memory, one left by a failed save stays `Pending`, and its key keeps getting a `409`.
- If the bank's answer arrives after that minute, for example because the gateway hung, the payment stays
  `Unknown`. The answer is only in the log.
- Idempotency keys never expire.
- When the database is down, a payment gets a `500`. A `503` would say more clearly to try again.
- By default, payments and idempotency keys are held in memory: a restart or a crash forgets them, even
  a payment that is at the bank. Two instances don't share them. Postgres solves both.
- There is no authentication, so all callers share the same keys.
- Without an `Idempotency-Key`, retrying a request can charge twice.
- A repeat with only the CVV changed counts as the same payment.
- Anyone who can reach the API can read the metrics.
- In memory, even a repeat with the same key can charge twice after a restart or a crash.

## Next steps

- Authentication, with keys that belong to a merchant

## Decisions

Why it is built this way, a page or less each:

1. [Stay on Java 17](docs/decisions/0001-java-17.md)
2. [Keep the template's contract and classes](docs/decisions/0002-keep-the-template.md)
3. [Call the bank while the merchant waits](docs/decisions/0003-call-the-bank-synchronously.md)
4. [Unknown outcomes and retries](docs/decisions/0004-unknown-outcomes-and-retries.md)
5. [Idempotency](docs/decisions/0005-idempotency.md)
6. [Store in memory first, behind ports](docs/decisions/0006-in-memory-first.md)
7. [What a 3 to 5 hour version would leave out](docs/decisions/0007-a-smaller-version.md)
8. [Keep payments in Postgres when asked to](docs/decisions/0008-postgres.md)
