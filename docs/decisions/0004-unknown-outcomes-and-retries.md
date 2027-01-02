# 4. Unknown outcomes and retries

Accepted, December 2026

## Context

When the bank doesn't answer, the shopper may or may not have been charged. The bank has no way to
ask what happened, and doesn't recognise a repeated payment.

## Decision

Say what is known, and never guess.

- **Surely not charged:** `Failed`, and the merchant gets `502`. This is when no connection could be
  opened, or the bank answered `503` or `4xx`.
- **Everything else:** `Unknown`, and the merchant gets `504` with the payment's `id` and a warning.

The gateway retries only when it never reached the bank, because then nothing was sent. It waits
200 ms and tries once.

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

Any other move is refused. Each one is kept with its reason and the part of the system that made it.

## Consequences

- A failure we don't recognise counts as `Unknown`. At worst the merchant is warned for nothing.
- An address that never answers takes about 4 seconds: two connection timeouts of 2 seconds.
- That `503` means "not processed" is an assumption. The simulator uses it for a bank that is down.
- A payment that is still `Pending` after a minute has no request working on it, so a job moves it to
  `Unknown`. This needs Postgres: in memory, a crash forgets the payment.
- Nothing moves a payment out of `Unknown` yet. The states allow it, but it needs a person or the
  bank's own records.

## Looking up an unknown payment: 200 or 504?

`GET /payment/{id}` returns `200`, status `Unknown` and the same warning as the `504`. The lookup
itself worked, and the uncertainty is about the payment.

The alternative is `504` here too. It protects a merchant whose code reads any `200` as "paid". But
a `504` usually means "try again", and trying again would not help. I keep `200` for now.

`Failed` payments return `404`.

`Pending` payments return `200` with status `Unknown` and the same warning. Either the bank hasn't
answered yet, or we couldn't save its answer. The merchant can't tell which, and doesn't need to:
`Unknown` already says not to retry freely, and a retry that charges twice is the worst outcome.
A `404` would suggest that the payment never existed.

## Alternatives

- **Retry every failure.** It could charge the shopper twice.
- **Treat a timeout as declined.** Simple, and sometimes false: the shopper may have been charged.

## When to revisit

When the bank offers a way to look up a payment or accepts an idempotency key of its own. Then
unknown payments could be settled automatically.
