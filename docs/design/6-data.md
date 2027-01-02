# 6. The data

## The tables

```mermaid
erDiagram
  payments ||--o{ payment_transitions : "has a history of"
  payments |o--o| idempotency_keys : "may belong to"
  payments {
    uuid id PK
    text state
    text last_four "the only digits we keep"
    int expiry_month
    int expiry_year
    text currency
    bigint amount "in the smallest unit"
    bigint version "grows with each save"
    timestamptz created_at
  }
  payment_transitions {
    uuid payment_id PK, FK
    int position PK "0 is the first change"
    text from_state
    text to_state
    text reason
    text actor
    timestamptz created_at
  }
  idempotency_keys {
    varchar idempotency_key PK
    text fingerprint "HMAC of the details"
    uuid payment_id "no foreign key"
    timestamptz created_at
  }
```

- **The history only grows.** Each change of state is a new row, saved in one transaction with the payment.
- **A key has no foreign key to its payment,** because it is taken a moment before the payment is saved.
- **One extra index,** only on `PENDING` payments, lets the job find the stuck ones without reading the
  table.

## The states

```mermaid
stateDiagram-v2
  [*] --> Pending : saved, before the bank is asked
  Pending --> Authorized : the bank said yes
  Pending --> Declined : the bank said no
  Pending --> Failed : the bank surely did nothing
  Pending --> Unknown : no clear answer, or stuck for a minute
  Unknown --> Authorized : allowed, but nothing does it yet
  Unknown --> Declined : allowed, but nothing does it yet
  Unknown --> Failed : allowed, but nothing does it yet
  Authorized --> [*]
  Declined --> [*]
  Failed --> [*]
```

`Rejected` isn't here. A rejected request never becomes a payment, so it has no id and no state.

## Where the card number goes

```mermaid
flowchart LR
  request["Request<br/>number and CVV"] --> details["CardDetails<br/>in memory, for one request"]
  details -->|"number and CVV"| bank["Bank"]
  details -->|"last four and expiry"| payment[("payments")]
  details -->|"HMAC of the details,<br/>without the CVV"| keys[("idempotency_keys")]
  details -->|"last four"| response["Response"]
  details -.-x|"never"| log["Logs and metrics"]

  classDef full fill:#fde7d9,stroke:#c75b12,color:#111
  classDef little fill:#dff3e4,stroke:#2e7d32,color:#111
  class request,details,bank full
  class payment,keys,response,log little
```

Orange has the full number, green never does.

Why an HMAC and not a plain hash: there are few possible card numbers, so someone with a stolen database
could try them all against a plain hash. Without the secret, they can't.
