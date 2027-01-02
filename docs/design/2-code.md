# 2. The code

The rules about payments are in the middle and know nothing about HTTP, the bank's format or SQL.
Everything else depends on them, never the other way round. `ArchitectureTest` fails the build otherwise.

## The layers

```mermaid
flowchart TB
  subgraph web["Web: controller, service, model, exception"]
    controller["PaymentGatewayController"]
    gatewayService["PaymentGatewayService"]
    validator["PaymentRequestValidator"]
    handler["CommonExceptionHandler"]
  end

  subgraph application["Application: what the gateway can do"]
    idempotent["IdempotentPaymentService"]
    process["ProcessPaymentService"]
    get["GetPaymentService"]
    settle["SettleStuckPaymentsService"]
  end

  subgraph domain["Domain: the rules about payments"]
    payment["Payment"]
    values["Money, CardDetails, CardNumber, ..."]
    repository{{"PaymentRepository"}}
  end

  subgraph infrastructure["Infrastructure: how it is done"]
    bankClient["SimulatorBankClient"]
    postgres["Postgres repositories"]
    memory["In-memory repositories"]
    job["StuckPaymentsJob"]
  end

  controller --> gatewayService
  gatewayService --> validator
  gatewayService --> idempotent
  gatewayService --> process
  gatewayService --> get
  idempotent --> process
  application --> domain
  web --> domain
  job --> settle
  infrastructure --> application
  infrastructure --> domain
```

The names in the web layer are the template's. What is behind them is ours.

## Ports and adapters

A port says what the application needs. An adapter does it. The application never learns which adapter it
got, and that is why one setting can move the payments to Postgres.

```mermaid
flowchart LR
  subgraph core["Application and domain"]
    services["Services"]
    bank{{"AcquiringBank"}}
    payments{{"PaymentRepository"}}
    keys{{"IdempotencyStore"}}
    fingerprints{{"PaymentDetailsFingerprinter"}}
    monitor{{"PaymentMonitor"}}
    stuck{{"StuckPayments"}}
    ids{{"PaymentIdGenerator"}}
    services --> bank & payments & keys & fingerprints & monitor & stuck & ids
  end

  bank -.- simulator["SimulatorBankClient"]
  payments -.- inMemory["InMemoryPaymentRepository"]
  payments -.- postgresPayments["PostgresPaymentRepository"]
  keys -.- inMemoryKeys["InMemoryIdempotencyStore"]
  keys -.- postgresKeys["PostgresIdempotencyStore"]
  fingerprints -.- hmac["HmacPaymentDetailsFingerprinter"]
  monitor -.- metrics["MicrometerPaymentMonitor"]
  monitor -.- log["LoggingPaymentMonitor"]
  stuck -.- postgresStuck["PostgresStuckPayments"]
  ids -.- uuid["UuidV7PaymentIdGenerator"]
```

Six-sided boxes are ports. Both storage adapters pass the same tests, `PaymentRepositoryContract` and
`IdempotencyStoreContract`.

## The Payment aggregate

```mermaid
classDiagram
  direction LR
  class Payment {
    <<aggregate root>>
    -PaymentId id
    -PaymentState state
    -CardSummary card
    -Money money
    -long version
    +pending(id, card, money)$ Payment
    +transitionTo(next, reason, actor)
    +transitions() List
    +newTransitions() List
  }
  class PaymentState {
    <<enumeration>>
    PENDING
    AUTHORIZED
    DECLINED
    FAILED
    UNKNOWN
    +canMoveTo(next) boolean
  }
  class StateTransition {
    <<value object>>
    from
    to
    reason
    actor
  }
  class CardSummary {
    <<value object>>
    lastFour
    expiry
  }
  class CardDetails {
    <<value object>>
    number
    expiry
    cvv
    +summary() CardSummary
  }
  class Money {
    <<value object>>
    long amount
    Currency currency
  }
  Payment --> PaymentState
  Payment *-- "0..*" StateTransition : history
  Payment *-- CardSummary
  Payment *-- Money
  CardDetails ..> CardSummary : keeps only the last four
```

- **Only `transitionTo` changes the state.** It refuses an illegal move and records a legal one, so no
  change is missing from the history.
- **`Payment` has no field for the full card number.** It can't be stored by mistake.
- **`version` makes two competing saves safe:** the second one is refused. See
  [Paying safely twice](4-paying-safely-twice.md).
