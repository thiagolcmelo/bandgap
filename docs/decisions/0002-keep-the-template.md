# 2. Keep the template's contract and classes

Accepted, December 2026

## Context

The template comes with a controller, response classes and tests. The gateway needs a richer model
than they offer: more states, money and card types, and a history.

## Decision

I keep the template's class names, paths and JSON as they are, and put the design behind them. HTTP,
the domain and the bank each have their own objects, and small mappers translate between them.

## Consequences

- The template's own tests pass unmodified, and anyone who knows it finds their way.
- The domain can change without changing the API.
- There is more mapping code than with one shared class.
- Some choices are inherited. `cardNumberLastFour` is a number, so `0012` is sent as `12` and has to
  be padded for display.

The additions to the contract:

- `POST /payment`, which takes the full card number and CVV as text.
- An optional `Idempotency-Key` header.
- A `message` on an `Unknown` payment. Other payments have exactly the template's fields.

## Alternatives

- **Rename and restructure freely.** Cleaner, but a reader would have to learn everything anew.
- **Use the template's classes everywhere.** Less code, but the rules would depend on the shape of
  the JSON.

## When to revisit

For a second version of the API, where the last four digits should be text.
