# 3. A payment, step by step

One question decides every answer: **could the shopper have been charged?**

```mermaid
flowchart TD
  request["POST /payment"] --> valid{"Are the details valid?"}
  valid -->|no| rejected["400 Rejected<br/>nothing is saved"]
  valid -->|yes| saved{"Could we save it<br/>as Pending?"}
  saved -->|no| error["500<br/>the bank isn't asked"]
  saved -->|yes| bank{"What did the bank do?"}
  bank -->|"said yes"| authorized["201 Authorized"]
  bank -->|"said no"| declined["201 Declined"]
  bank -->|"surely did nothing"| failed["502<br/>Failed"]
  bank -->|"we can't tell"| unknown["504 with the id<br/>Unknown"]
  authorized & declined & failed & unknown --> stored{"Could we save<br/>the outcome?"}
  stored -->|yes| answer["That answer"]
  stored -->|no| lost["504 with the id<br/>stays Pending for now"]

  classDef safe fill:#dff3e4,stroke:#2e7d32,color:#111
  classDef maybe fill:#fde7d9,stroke:#c75b12,color:#111
  class rejected,error,failed,declined safe
  class unknown,lost maybe
```

Green: surely not charged. Orange: maybe charged, so the merchant must not simply try again.

## The bank answers

```mermaid
sequenceDiagram
  autonumber
  participant M as Merchant
  participant W as PaymentGatewayService
  participant P as ProcessPaymentService
  participant R as PaymentRepository
  participant B as Bank
  M->>W: POST /payment
  W->>W: check every field
  W->>P: handle(card, money)
  P->>R: save Pending
  Note over P,B: From the next step on, the shopper may be charged
  P->>B: authorize
  B-->>P: authorized or declined
  P->>R: save Authorized or Declined
  P-->>W: payment
  W-->>M: 201 with the last four digits
```

Step 4 comes before step 5 on purpose. If the gateway stops while the bank has the payment, there is a
record that says so.

`Declined` is a `201` too: the payment was made and has an id, and the bank's answer is no.

## The details are wrong

```mermaid
sequenceDiagram
  participant M as Merchant
  participant W as PaymentGatewayService
  participant B as Bank
  M->>W: POST /payment, expired card and no CVV
  W->>W: check every field
  W-->>M: 400 Rejected, with both mistakes
  Note over W,B: Nothing is saved,<br/>and the bank isn't asked
```

## The bank can't be reached

```mermaid
sequenceDiagram
  participant M as Merchant
  participant P as Gateway
  participant B as Bank
  M->>P: POST /payment
  P->>P: save Pending
  P-xB: connect, refused or no connection in 2 s
  Note over P: 200 ms pause
  P-xB: connect again, once
  P->>P: save Failed
  P-->>M: 502, not charged, safe to try again
```

This is the only case with a retry. Nothing was sent, so the bank can't have charged anyone. If the
bank answers with a `503` or a `4xx`, the payment is `Failed` too, but isn't tried again.

## The bank doesn't answer

```mermaid
sequenceDiagram
  participant M as Merchant
  participant P as Gateway
  participant B as Bank
  M->>P: POST /payment
  P->>P: save Pending
  P->>B: authorize
  Note over P,B: 10 seconds pass
  P->>P: save Unknown
  P-->>M: 504 with the id and a warning
  M->>P: GET /payment/{id}
  P-->>M: 200, status Unknown, the same warning
```

The same happens if the bank answers with something we can't read, or with a `500`. It may have charged
the shopper and only its answer got lost. Asking again could charge twice, so
the gateway says what it knows.
