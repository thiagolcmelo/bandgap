# 1. The system

A merchant asks the gateway to charge a card. The gateway asks the bank, keeps the result, and lets the
merchant look it up later. Everything else is there to store payments or to see what is going on.

## What runs

```mermaid
flowchart LR
  merchant(["Merchant"])
  person(["Person on call"])

  subgraph ours["What we run"]
    gateway["Gateway<br/>Java 17, Spring Boot"]
    postgres[("Postgres<br/>payments and keys")]
    subgraph watching["To see what is going on"]
      prometheus["Prometheus<br/>metrics"]
      alloy["Alloy<br/>reads the log file"]
      loki["Loki<br/>log lines"]
      grafana["Grafana<br/>one dashboard"]
    end
  end

  bank["Bank<br/>here a simulator"]

  merchant -->|"POST /payment<br/>GET /payment/{id}"| gateway
  gateway -->|"card and amount"| bank
  gateway -->|"SQL"| postgres
  prometheus -->|"reads every 5 s"| gateway
  prometheus -->|"reads, through<br/>postgres-exporter"| postgres
  gateway -.->|"writes a file"| alloy
  alloy --> loki
  grafana --> prometheus
  grafana --> loki
  person --> grafana
```

- **Only the bank and the storage are needed for a payment.** The gateway doesn't know that Prometheus,
  Alloy, Loki or Grafana exist. They read from it, and it never calls them.
- **Postgres is optional.** By default the payments are in memory, so that the gateway starts without a
  database. One setting, `persistence.store`, changes that.
- **The full card number goes along one arrow only,** from the gateway to the bank.

## What happens when a part is down

| Down | New payments | Looking up a payment |
|---|---|---|
| The bank, no connection | `502`. Tried twice, and surely not charged | Works |
| The bank, no answer | `504` with the payment's `id` after 10 seconds. Maybe charged | Works |
| Postgres, before the bank is asked | `500`. Not charged, and the bank isn't asked | `500` |
| Postgres, while the bank answers | `504` with the `id`. Maybe charged | `500` until it is back |
| Prometheus, Alloy, Loki or Grafana | Work | Works |
| The gateway itself | No answer. What was at the bank is `Unknown` a minute or so after the restart | No answer |

The last row is true with Postgres. In memory, a crash forgets the payments.

## Where the time goes

Almost all of a payment's time is the bank's. The gateway waits for it with a thread, and lets go of the
database meanwhile.

```mermaid
sequenceDiagram
  participant M as Merchant
  participant T as A gateway thread
  participant D as Database
  participant B as Bank
  M->>+T: POST /payment
  T->>D: save as Pending
  Note over T,D: The connection goes<br/>back to the pool
  T->>+B: authorize, up to 10 s
  Note over T,B: The thread waits. No transaction is open
  B-->>-T: authorized
  T->>D: save as Authorized
  T-->>-M: 201
```

So a slow bank uses up threads (200) long before it can use up database connections (10).
