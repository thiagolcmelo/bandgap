# 5. When things break

The gateway can stop at any moment, for example in a crash or a deployment gone wrong. What matters is
what is already in Postgres when that happens.

## A crash at each step

```mermaid
flowchart LR
  a["Take the key"] --> b["Save as Pending"] --> c["Ask the bank"] --> d["Save the outcome"] --> e["Answer"]

  a -.->|"crash here"| a1["The key is taken,<br/>but there is no payment.<br/>Not charged.<br/>The merchant needs a new key"]
  b -.->|"crash here"| b1["Pending, not charged,<br/>but we can't be sure.<br/>The job makes it Unknown"]
  c -.->|"crash here"| c1["Pending, maybe charged.<br/>The job makes it Unknown"]
  d -.->|"crash here"| d1["Everything is stored.<br/>A repeat gets the answer"]

  classDef safe fill:#dff3e4,stroke:#2e7d32,color:#111
  classDef maybe fill:#fde7d9,stroke:#c75b12,color:#111
  class a1,d1 safe
  class b1,c1 maybe
```

Each label says what is left behind if the gateway stops right after that step. No step leaves a charge
without a record. The worst case is a record that says "we don't know".

In memory, a crash forgets the keys and the payments, so a repeat can charge twice. That is the reason for
Postgres.

## The bank answered, but we can't save it

```mermaid
sequenceDiagram
  participant M as Merchant
  participant G as Gateway
  participant D as Postgres
  participant B as Bank
  M->>G: POST /payment
  G->>D: save Pending
  G->>B: authorize
  B-->>G: authorized
  G-xD: save Authorized, the database is down
  G->>G: log the id and the bank's answer
  G-->>M: 504 with the id and a warning
```

The shopper was charged, so a plain `500` would be dangerous: it sounds like "try again".

## The job settles what was left behind

```mermaid
sequenceDiagram
  participant M as Merchant
  participant G as Gateway
  participant D as Postgres
  participant J as Job, every 30 s
  M->>G: POST, key order-1
  G->>D: key and Pending are saved
  Note over G: crash, while the bank has it
  M->>G: POST, key order-1, after the restart
  G-->>M: 409, still in progress
  J->>D: Pending for over a minute?
  D-->>J: this one
  J->>D: save Unknown, if the version is still the same
  M->>G: POST, key order-1
  G-->>M: 504 with the id, don't pay again
```

The job doesn't find out what the bank did, and it never asks the bank again. It stops the gateway from
saying "in progress" when nothing is. A person still has to ask the bank, and the dashboard shows that
someone should.

## Who notices what

| What happened | Where it shows first |
|---|---|
| The bank is slow or silent | "Unknown outcomes", and the orange part of "What the busy threads wait for" |
| The database is slow | The red part of that same panel, then "Connection wait" |
| The gateway crashed in the middle | "Given up on", and "Stuck payments" for a moment before |
| An answer couldn't be saved | "Not saved". The log has the id and the bank's answer |
| A merchant sends bad requests | "Rejections" |
