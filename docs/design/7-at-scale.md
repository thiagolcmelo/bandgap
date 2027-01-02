# 7. At scale

Nothing on this page is built, except where it says so. It is what I would do next, in order, and why.

## Several gateways, which works today

```mermaid
flowchart LR
  merchants(["Merchants"]) --> balancer["Load balancer<br/>not built"]
  balancer --> g1["Gateway 1"]
  balancer --> g2["Gateway 2"]
  balancer --> g3["Gateway 3"]
  g1 & g2 & g3 --> postgres[("One Postgres")]
  g1 & g2 & g3 --> bank["Bank"]

  classDef todo stroke-dasharray: 5 5
  class balancer todo
```

The gateways share nothing but the database. It decides who gets a key and whose save wins, so two
requests with the same key are safe even if they reach different gateways. The job runs in each of them.

## What fills up first

With a healthy bank that answers in 200 ms, one gateway's 200 threads are enough for about 1,000 payments
a second. With a silent bank, each payment holds its thread for 10 seconds, and the same gateway handles
about 20.

```mermaid
flowchart TD
  slow["The bank gets slow"] --> threads["Every thread waits for it"]
  threads --> queue["New requests queue,<br/>even lookups that don't need the bank"]
  queue --> breaker["1. A circuit breaker:<br/>after many failures, answer 502 at once"]
  queue --> limit["2. A limit on payments at the bank,<br/>so lookups always have threads"]
  queue --> virtual["3. Virtual threads, Java 21:<br/>waiting costs almost nothing"]

  classDef todo stroke-dasharray: 5 5
  class breaker,limit,virtual todo
```

More threads alone would only send more payments to a bank that is already in trouble.

## What I would add, and when

| When | Add | Because |
|---|---|---|
| Before real merchants | Authentication, with keys that belong to a merchant | Today all callers share the same keys |
| Before real merchants | A way to ask the bank about a payment, or the bank's own idempotency key | `Unknown` payments could then settle themselves |
| The bank has bad days | A circuit breaker, and a limit per bank | One slow bank must not stop everything |
| Merchants want to be told | An outbox table and webhooks | A change of state and its message are saved together, so none is lost |
| Lookups slow down payments | A read replica for lookups | They can be a moment old, but payments can't |
| The tables get very big | Partitions by month, and keys that expire | Old payments are rarely read |

## Answer first, ask the bank later?

```mermaid
sequenceDiagram
  participant M as Merchant
  participant G as Gateway
  participant W as Worker
  participant B as Bank
  M->>G: POST /payment
  G-->>M: 202 with the id, Pending
  W->>B: authorize
  B-->>W: authorized
  W-->>M: webhook, Authorized
```

It frees the threads, but the worker needs the full card number later, so it would have to be stored. It
also doesn't solve the hard case: a crash after asking the bank is just as unclear. The challenge wants the
answer in the reply, so the gateway waits. See
[decision record 3](../decisions/0003-call-the-bank-synchronously.md).
