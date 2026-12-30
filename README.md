# bandgap

A payment gateway for the [Checkout.com engineering assessment](https://github.com/cko-recruitment/),
built from the official Java template.

## Run it

You need Docker and a JDK (Gradle downloads Java 17 if it is missing).

```bash
docker compose up -d bank_simulator
```

```bash
./gradlew bootRun
```

Or run both in Docker, without Java:

```bash
docker compose --profile app up -d --wait
```

This downloads the gateway from [Docker Hub](https://hub.docker.com/r/thiagolcmelo/bandgap), or
builds it here if it can't. Once downloaded it is kept, so to get a newer one:

```bash
docker compose --profile app pull
```

To stop everything:

```bash
docker compose --profile app down
```

The API is on port 8090, with Swagger UI at <http://localhost:8090/swagger-ui/index.html>.

## Try it

Make a payment:

```bash
curl -i localhost:8090/payment -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

```json
{"id":"<uuid>","status":"Authorized","cardNumberLastFour":8877,"expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100}
```

Retrieve it, using the `id` from the response:

```bash
curl -i localhost:8090/payment/<id>
```

Send the same payment twice with an `Idempotency-Key`. Run this command two times:

```bash
curl -i localhost:8090/payment -H 'Idempotency-Key: order-1001' -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"cvv":"123"}'
```

Both answers have the same `id`: the shopper is charged once. Now use that key for another amount,
and it is refused with `422`:

```bash
curl -i localhost:8090/payment -H 'Idempotency-Key: order-1001' -H 'Content-Type: application/json' -d '{"cardNumber":"2222405343248877","expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":999,"cvv":"123"}'
```

The simulator counts the requests it gets, so you can check that repeats never reach the bank:

```bash
curl -s localhost:2525/imposters/8080 | grep numberOfRequests
```

The bank simulator decides by the last digit of the card number:

| Card ends in | Response |
|---|---|
| 1, 3, 5, 7, 9 | `201`, `Authorized` |
| 2, 4, 6, 8 | `201`, `Declined` |
| 0 | `502`, `Bank unavailable` |

If every payment returns `502`, something else on your machine (a local Kubernetes cluster, for
example) may be answering on port 8080. Point the gateway at the simulator over IPv6 instead:

```bash
BANK_URL='http://[::1]:8080' ./gradlew bootRun
```

## Paying safely more than once

If a merchant loses the answer to a payment, it can't know whether the shopper was charged. With an
`Idempotency-Key` it can send the request again. One key means one payment, and the bank is asked at
most once for it. The key is optional: without one, two identical requests are two payments.

| The first request with this key | A repeat gets |
|---|---|
| Was authorized or declined | The same `201`, body and `Location` |
| Has an unknown outcome | The same `504` and `id` |
| Failed, so nobody was charged | The same `502`. To try again, use a new key |
| Is still in progress | `409`. Try again shortly |
| Was for a different payment | `422` |
| Was rejected, or failed before the bank was asked with a `500` | A fresh attempt, as the key was not used up |

```mermaid
flowchart TD
  R[Request with a key] --> V{Valid?}
  V -->|no| B[400, key not used]
  V -->|yes| C{Claim the key}
  C -->|free| S[Save as Pending] --> Bank[Ask the bank] --> O[Save the outcome]
  C -->|same request| P[Read that payment] --> A[Same answer, or 409 if Pending]
  C -->|different request| U[422]
```

Two requests are the same if the card number, expiry date, amount and currency match. We keep an
HMAC of those, which is a hash that needs a secret, and never the card data itself.

Limits to know about:

- A changed CVV alone isn't noticed, because nothing derived from a CVV may be stored.
- If the bank answers but we can't save its answer, repeats get `409` until something resolves that
  payment. Nothing does yet.
- Keys are shared by all callers until there is authentication.
- Keys never expire, and a restart forgets them together with the payments.

## Rejected payments

An invalid request, including an expired card, gets `400`. No payment is created, so there is no
id, and the bank is not called. Every problem is reported at once:

```json
{
  "status": "Rejected",
  "message": "The payment request is invalid",
  "errors": [
    {"field": "cardNumber", "message": "Card number must be 14 to 19 digits"},
    {"field": "currency", "message": "Unsupported currency"}
  ]
}
```

`amount`, `expiryMonth` and `expiryYear` must be JSON numbers, not text. A body that can't be read
is also `Rejected`, with an empty `errors` list.

## When the bank fails

The question is always whether the shopper could have been charged:

| What happened | State | `POST /payment` |
|---|---|---|
| Connection refused, connection timeout, `503` or `4xx` | `Failed`: not charged | `502`, `Bank unavailable` |
| No answer in time, connection lost, other `5xx`, unreadable reply, anything else | `Unknown`: may have been charged | `504`, with the payment `id` and a warning |

```json
{"id":"<uuid>","message":"The payment outcome is unknown and the card may have been charged"}
```

A payment is saved as `Pending` before the bank is asked, so an unclear answer still leaves a
record. If the bank answers but we can't save its answer, the merchant gets the same `504` and the
record stays `Pending`.

The gateway tries again only when it never reached the bank, because then nothing was sent. It
pauses for 200 ms (`bank.retry-pause`) and retries once. A refused connection still fails quickly,
but an address that never answers takes about 4 seconds: two connection timeouts of 2 seconds each.

Looking up an `Unknown` payment gives the payment with the same warning:

```json
{"id":"<uuid>","status":"Unknown","cardNumberLastFour":8877,"expiryMonth":4,"expiryYear":2030,"currency":"GBP","amount":100,"message":"The payment outcome is unknown and the card may have been charged"}
```

`Pending` and `Failed` are internal: `GET /payment/{id}` returns `404` for them.

That a `503` means "not processed" is an assumption. The simulator uses it for a bank that is down,
but doesn't say whether a payment could have gone through first.

```mermaid
stateDiagram-v2
  [*] --> Pending
  Pending --> Authorized
  Pending --> Declined
  Pending --> Failed
  Pending --> Unknown
  Unknown --> Authorized
  Unknown --> Declined
  Unknown --> Failed
```

Any other move is refused. Each move is kept with its reason and the part of the system that made it.

## Two writers, one payment

Each payment carries the version it was read at, and a save is refused if a newer one is already
stored. So when two threads change the same payment, exactly one wins and no history is lost. In
memory the check and the write are one `ConcurrentHashMap.compute`. In a database it will be
`UPDATE ... WHERE id = ? AND version = ?`. The tests in `PaymentRepositoryContract` apply to both.

## Other errors

Every error has a `message`. A wrong method, media type or path keeps its usual status (`405`,
`415`, `404`), and anything unexpected is a `500` with `Something went wrong`. The log then has the
stack trace without the exception messages, because those can quote a card number.

## The contract

The template's paths and response fields are unchanged, except that an `Unknown` payment also has a
`message`. `POST /payment` is new, and its request takes the full card number and CVV as text:

| Field | Example |
|---|---|
| `cardNumber` | `"2222405343248877"` |
| `expiryMonth`, `expiryYear` | `4`, `2030` |
| `currency` | `"GBP"`, `"USD"` or `"EUR"` |
| `amount` | `100` (minor units) |
| `cvv` | `"123"` |

The template's `snake_case` names (`card_number`, `expiry_month`, `expiry_year`) are accepted too.

`cardNumberLastFour` is a number, as in the template, so a card ending `0012` returns `12`.
Pad it to four digits with leading zeros when displaying it.

## Layout

Packages under `com.checkout.payment.gateway`, named after their DDD role:

| Package | Holds |
|---|---|
| `domain.aggregate` | `Payment`, the aggregate root |
| `domain.valueobject` | `Money`, `CardDetails`, `ExpiryDate` and the rest |
| `domain.repository` | The repository interface |
| `application.service` | One application service per use case |
| `application.port` | What the services need from outside, such as the acquiring bank |
| `infrastructure` | Adapters behind the ports and repositories |
| `configuration` | Which implementation is used for each |

The template's `controller`, `model`, `service` and `repository` packages are the HTTP layer.

## Test

```bash
./gradlew check
```

The acceptance tests say in plain English what the gateway promises. They are the `.feature` files
in [`src/test/resources/features`](src/test/resources/features), and they run against the whole
application over HTTP, with a pretend bank. `check` includes them. To run only them:

```bash
./gradlew test --tests '*AcceptanceTest'
```

A readable report is then in `build/reports/acceptance-tests.html`.

## Not done yet

- Nothing resolves an `Unknown` payment yet, or one left `Pending` by a crash.
- Without an `Idempotency-Key`, retrying a request can charge twice.
- Payments and idempotency keys are held in memory and lost on restart.
