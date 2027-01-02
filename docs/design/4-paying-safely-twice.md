# 4. Paying safely twice

A merchant that gets no answer will send the request again. With an `Idempotency-Key`, that can't charge
the shopper twice: **one key means one payment, and the bank is asked at most once for it.**

## What a key can lead to

```mermaid
flowchart TD
  request["POST /payment<br/>with a key"] --> claim{"Is the key free?"}
  claim -->|"yes, now it's ours"| pay["Pay as usual"]
  claim -->|taken| same{"Same payment details?"}
  same -->|no| reused["422<br/>key used for another payment"]
  same -->|yes| done{"Does that payment<br/>have an outcome?"}
  done -->|yes| repeat["The first answer again"]
  done -->|"not yet"| progress["409 with the id"]
```

"Same details" is decided by a fingerprint, an HMAC of the card number, its expiry date, the amount and the
currency. The card number itself isn't stored with the key. The CVV isn't part of it.

## A lost answer

```mermaid
sequenceDiagram
  participant M as Merchant
  participant G as Gateway
  participant K as Keys
  participant B as Bank
  M->>G: POST, key order-1
  G->>K: claim order-1 for payment 7
  K-->>G: yours
  G->>B: authorize
  B-->>G: authorized
  G--xM: 201, lost on the way
  M->>G: POST, key order-1 again
  G->>K: claim order-1 for payment 8
  K-->>G: taken by payment 7, same details
  G->>G: read payment 7
  G-->>M: 201, the same answer
  Note over G,B: The bank was asked once
```

The key points to the payment, not to a copy of the answer. So there is no second copy that could differ.

## Two requests at the same moment

```mermaid
sequenceDiagram
  participant A as Request A
  participant K as Keys
  participant B as Request B
  par
    A->>K: claim order-1
  and
    B->>K: claim order-1
  end
  Note over K: INSERT ... ON CONFLICT DO NOTHING<br/>Exactly one row gets in
  K-->>A: yours
  K-->>B: taken by A's payment
  A->>A: ask the bank
  B-->>B: 409 with the id of A's payment
```

Checking first and writing afterwards would let both through. Here the check and the write are one step.

## Two saves of the same payment

The same idea protects the payment itself, for example when a late answer meets the job for stuck
payments.

```mermaid
sequenceDiagram
  participant A as Request
  participant D as payments
  participant J as Job
  A->>D: read payment 7, version 1
  J->>D: read payment 7, version 1
  A->>D: UPDATE ... WHERE id = 7 AND version = 1
  D-->>A: 1 row, now version 2
  J->>D: UPDATE ... WHERE id = 7 AND version = 1
  D-->>J: 0 rows, so it is refused
  Note over J: The job lets it go. The bank's outcome stays
```

If the job is first, the request's save is refused instead. The merchant gets the `504` with the id, and the
bank's answer is only in the log. That takes an answer more than a minute late, and the gateway stops
waiting for the bank after 10 seconds.

## When the key is given back

Only if the payment could not be saved as `Pending`. The bank wasn't asked yet, so trying again with the
same key is safe. Once the bank may have been asked, the key is kept whatever happens. That is why a
repeat after a `502` gets the same `502`: a new try needs a new key.
