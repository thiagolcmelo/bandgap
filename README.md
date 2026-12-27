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

## The contract

The template's paths and response fields are unchanged. `POST /payment` is new, and its request
takes the full card number and CVV as text:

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

## Not done yet

- A bank failure saves nothing, so an ambiguous timeout could leave a charge unrecorded.
- There is no idempotency, so retrying a request can charge twice.
- Payments are held in memory and lost on restart.
