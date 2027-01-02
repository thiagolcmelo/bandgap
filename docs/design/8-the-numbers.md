# 8. The numbers

**In one sentence:** one gateway handles about 1,000 payments a second when the bank takes 200 ms, and its
200 threads are the limit, not the database.

*Measured* numbers come from one laptop that ran the gateway, Postgres, the bank and the load tool at the
same time. *Estimated* numbers are arithmetic on top of them. Trust the order of magnitude, not the digits.

## The sum behind everything

> busy threads = payments per second × seconds each one takes

There are 200 threads, so the speed of the bank decides how much one gateway can do:

| The bank takes | 200 threads allow, *estimated* | *Measured* |
|---|---|---|
| 200 ms | 200 / 0.2 = 1,000 a second | 963 a second |
| 1 s | 200 / 1 = 200 a second | |
| 10 s, until we give up | 200 / 10 = 20 a second | about 20 a second |

With twice as many connections, the gateway still did 967 a second. Every payment only took twice as long.

## What one gateway did

*Measured*, warmed up, every payment with its own key:

| | A second | Half are faster than | 99% are faster than | The limit |
|---|---|---|---|---|
| Payments, bank at 200 ms | 963 | 206 ms | 248 ms | Threads |
| Payments, instant bank | about 1,600 | 12 ms | 25 ms | The laptop's processor |
| Payments, instant bank, in memory | about 4,000 | 4 ms | 18 ms | The laptop's processor |
| Lookups | about 7,500 | 2 ms | 7 ms | The laptop's processor |

The times are for 200 connections in the first row and 20 in the others.

- **With Postgres, the gateway adds about 6 ms to the bank's 200.** A payment needs three commits: the key,
  `Pending` and the outcome.
- **More database connections didn't help.** 20 or 40 instead of 10 gave about the same.
- **A new gateway is slow at first.** In its first 10 seconds it handled about a third of what it did half a
  minute later, because Java is still compiling the busy parts. New ones should get traffic slowly.

## Is that enough?

Take a merchant platform with **1 million payments a day**:

| | |
|---|---|
| On average | 1,000,000 / 86,400 s = 12 a second |
| At a peak ten times higher | 120 a second |
| Threads busy at that peak | 120 × 0.2 s = 24 of 200 |
| If the bank gets five times slower | 120 of 200 |
| If the bank goes silent | 1,200 needed, 200 there. New requests queue |

One gateway is enough for the load, with room to spare. A second one is there for when the first one stops.
What hurts at this size isn't the number of payments but a silent bank.

## Disk

*Measured* after 838,000 payments: about 515 bytes each, with the key, the history and the indexes.

| Payments a second, on average | A day | A year |
|---|---|---|
| 12 | 0.5 GB | 0.2 TB |
| 100 | 4.5 GB | 1.6 TB |
| 1,000 | 45 GB | 16 TB |

Postgres also writes about 1,250 bytes per payment to its write-ahead log. Nothing is ever deleted today, so
at 100 a second partitions and keys that expire are needed within the first year or so.

## What each next step would buy

All *estimated*, with the bank at 200 ms. Each step moves the limit somewhere else.

```mermaid
flowchart TD
  now["<b>Today, one gateway</b><br/>1,000 a second<br/>Limit: threads"]
  more["<b>Three gateways</b><br/>3,000 a second<br/>Limit: threads again"]
  virtual["<b>Virtual threads, Java 21</b><br/>1,500 or more per gateway<br/>Limit: the gateway's processor"]
  database["<b>A bigger Postgres, 16 cores</b><br/>about 6,000 a second in total<br/>Limit: one machine takes all writes"]
  shards["<b>Payments split by merchant</b><br/>over several databases<br/>Limit: the bank"]
  now --> more --> virtual --> database --> shards

  classDef built fill:#dff3e4,stroke:#2e7d32,color:#111
  classDef todo stroke-dasharray: 5 5
  class now built
  class more,virtual,database,shards todo
```

- **Three gateways** need no new code, only a load balancer. At 10 connections each, they use 30 of the 100
  that Postgres allows by default.
- **Virtual threads** remove the 200. The gateway used 2.9 cores at 963 a second and 5.4 in its fastest
  run, so there is room. They need a limit on payments at the bank: at 1,500 a second, a silent bank
  would collect 15,000 waiting payments in 10 seconds.
- **The database** used about 2.6 cores for 1,600 payments a second, so about 600 per core. 16 cores kept 60%
  busy make about 6,000. This is the least certain number here, because disks and locks don't grow with cores.
- **A circuit breaker** isn't in the picture, because it doesn't make a good day faster. On a bad day, it
  turns "20 a second, and lookups that wait up to 10 seconds" into an answer at once.

## How it was measured

Code of 2 January 2027, Java 17, Postgres 18 in Docker with its default settings, on an Intel Core Ultra 7
155U with 62 GB of memory and an NVMe disk. The bank was a small program that waits a fixed time and says yes.
Each run was measured after at least 35 seconds of warm-up. Runs differed by about 15%.

**Not measured:** a real network, gateways and database on their own machines, hours of load, and tables with
hundreds of millions of rows. Two gateways on the same laptop were no faster than one, because both share
its processor. Before promising any of these numbers, I would repeat the test on the real machines.
