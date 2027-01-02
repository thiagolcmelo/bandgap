# 5. Idempotency

Accepted, December 2026

## Context

A merchant that loses our answer can't know if the shopper was charged. It needs a safe way to ask
again. The bank can't help, because it doesn't recognise repeats.

## Decision

A merchant may send an `Idempotency-Key`. One key means one payment, and the bank authorizes it at
most once. The key is optional: without one, identical requests are separate payments.

```mermaid
flowchart TD
  R[Request with a key] --> V{Valid?}
  V -->|no| B[400, key not used]
  V -->|yes| C{Claim the key}
  C -->|free| S[Save as Pending] --> Bank[Ask the bank] --> O[Save the outcome]
  C -->|same details| P[Read that payment] --> A[Same answer, or 409 if Pending]
  C -->|different details| U[422]
```

- **Claiming is one atomic step,** so of many requests at once exactly one asks the bank.
- **The key points to the payment,** and the answer is always read from there. No second copy of the
  answer can go out of date.
- **Requests are compared by a fingerprint** of the card number, expiry date, amount and currency.
  It is an HMAC, a hash that needs a secret, so card numbers can't be found by trying them all.

## Consequences

- A repeat of a failed payment gets the same `502`. To try again, the merchant uses a new key.
- If the bank answered but we couldn't save it, repeats get `409` until something resolves that
  payment. Nothing does yet. A crash while the bank is asked leaves the same, in Postgres.
- The `409` carries the payment's `id`, so a merchant that lost our first answer can look it up. The
  `422` doesn't: the key belongs to another payment, and its `id` is no help with this one.
- A changed CVV isn't noticed, because nothing derived from a CVV may be stored.
- Keys never expire, and all callers share them until there is authentication. In memory, a restart
  forgets them.

## Alternatives

- **Make the key mandatory.** Safer, but it breaks clients that follow the template.
- **Detect repeats without a key,** by card and amount. Two equal purchases are sometimes real.
- **Hold a lock while the bank is asked.** Repeats would wait and hold a thread each.

## When to revisit

With authentication, keys should belong to a merchant. In Postgres, they should expire after a
while.
