# 8. Keep payments in Postgres when asked to

Accepted, January 2027

## Context

In memory, a restart forgets every payment and every idempotency key. A merchant that repeats a payment
after a crash could then charge the shopper twice. Only one instance can run.

## Decision

`persistence.store` chooses the storage: `in-memory`, the default, or `postgres`. One setting moves the
payments and the keys together, because keeping only one of them would bring back the double charge. An
unknown value stops the start.

- **The services didn't change,** and the domain only learned to say which changes of state are new.
  Postgres is two more adapters, and they pass the same contract tests as the ones in memory.
- **The database settles the races.** A save is `UPDATE ... WHERE id = ? AND version = ?`, and a key is
  taken with `INSERT ... ON CONFLICT DO NOTHING`.
- **No transaction is open while the bank is asked.** The key and the `Pending` payment are stored
  before the call, so a crash leaves a trace, and a slow bank doesn't hold database connections.
- **The history is a table.** Each change of state is a new row, saved in one transaction with the
  payment. Rows are never changed.
- **Flyway** creates the tables when the gateway starts. **jOOQ** writes the SQL, with classes generated
  from those same migrations, so a column that doesn't exist fails the build.

## Consequences

- Payments and keys survive a crash, and several instances can share them.
- A payment that was at the bank during a crash stays `Pending`, and its key gets `409` from then on.
  The bank isn't asked again. Something has to settle such payments, and nothing does yet.
- If the gateway dies between taking a key and saving its payment, the key is taken for good, with no
  payment. Its `409` carries an `id` that finds nothing. Nobody was charged, and the merchant needs a
  new key.
- If the database is down, payments get a `500` and the bank isn't asked. If it goes down while the bank
  is answering, the merchant gets the `504` with the `id`.
- Spring Boot chooses a jOOQ that needs Java 21, so an older one, 3.19, is set by hand.
- The fingerprint secret must be kept. If it changes, a repeat of an earlier payment gets a `422`.

## Alternatives

- **JPA with Hibernate.** More familiar to many, but it hides the SQL that settles the races, and here
  that SQL is the point.
- **Postgres always.** One way to run it, but the reviewer and the template's tests would need a
  database.
- **A Spring profile instead of a setting.** It works, but a profile says where the gateway runs, and this
  is a choice of one part.

## When to revisit

- **An index on `Pending` payments** comes with the job that looks for them. Today every query uses a
  primary key.
- **Migrations as their own step,** before the new version starts, once many instances are deployed.
  Then the gateway's own user doesn't need the right to change tables.
