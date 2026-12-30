# 7. What a 3 to 5 hour version would leave out

Accepted, December 2026

## Context

This gateway took longer than a small exercise needs. It helps to know which parts are essential and
which were a choice.

## Decision

A version for 3 to 5 hours would **keep**:

- Paying and looking up a payment, with validation that reports every problem at once
- Never storing or logging the card number or CVV
- Money in minor units, never as a decimal
- The difference between "not charged" and "maybe charged"
- Tests for each of those

It would **leave out**, and mention in the README instead:

| Left out | Cost |
|---|---|
| Idempotency keys | A merchant that retries can charge twice. The first thing to add back |
| Versioned saves | None, until a second part of the system changes payments |
| The history of each payment | No record of why a payment ended as it did |
| The automatic retry | More `502` answers during short network problems |
| Plain-English acceptance tests | The API tests would remain |
| The image on Docker Hub | The gateway runs with `./gradlew bootRun` |

It would also use fewer packages: one service, one repository and one bank client.

## Consequences

The smaller version is quicker to read. This one shows more of what a gateway needs when things
fail, and its parts can be explained one at a time.

## When to revisit

If a part here can't be explained by a failure or a need, it should go.
