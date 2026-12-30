# 6. Store in memory first, behind ports

Accepted, December 2026

## Context

The hard part of a gateway is what happens when things fail or run at the same time. A database is
needed in production, but it doesn't make those rules right.

## Decision

I get the core right first, with storage in memory. The core only knows interfaces: ports and
repositories. The classes around them are adapters. ArchUnit fails the build if the domain or the
application code starts to depend on Spring, HTTP or storage.

The storage is already safe with many threads:

- Each payment carries the version it was read at. A save is refused if a newer one is stored, so of
  two writers exactly one wins and no history is lost.
- The check and the write are one `ConcurrentHashMap.compute`. In a database they will be
  `UPDATE ... WHERE id = ? AND version = ?`.

## Consequences

- The core can be read and tested without Spring, a web server or a database.
- A restart loses all payments and keys, and only one instance can run.
- `PaymentRepositoryContract` and `IdempotencyStoreContract` describe what any storage must do. The
  next one has to pass the same tests.

## Alternatives

- **Postgres from the start.** Closer to production, but the rules and the database would have been
  debugged together.
- **An in-memory database such as H2.** It behaves differently from Postgres where it matters most,
  with several writers at once.

## When to revisit

Next: Postgres is the first planned step.
