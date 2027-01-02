# 3. Call the bank while the merchant waits

Accepted, December 2026

## Context

A shopper is at the checkout and wants to know if the payment went through. The bank normally
answers in one request.

## Decision

`POST /payment` calls the bank and answers with the outcome. There is no queue in between.

Before the call, the payment is saved as `Pending`, so there is a record even if the answer never
comes or can't be saved. With [Postgres](0008-postgres.md) it also survives a crash of the gateway.

## Consequences

- The merchant gets the answer in one request, and the flow is easy to follow.
- A slow bank makes slow payments, for at most 10 seconds plus the time to connect.
- Waiting requests hold threads. See [Stay on Java 17](0001-java-17.md).

## Alternatives

- **Put payments on a queue such as Kafka and answer `202`.** It absorbs peaks, but the merchant has
  to ask again or receive a callback, and the shopper still waits. A message delivered twice could
  also charge twice.
- **Answer with an `id` at once and ask the bank later.** The merchant never waits, but we would have to
  store the card number and the CVV until then. A crash after asking the bank is just as unclear.

## When to revisit

If the bank starts to answer later instead of at once.

Events for what happens *after* a payment, such as telling other systems, are a good use of a queue.
They are not built. The plan is to save them together with the payment and publish them afterwards
(a transactional outbox).
