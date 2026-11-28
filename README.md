# ledger-service

[![CI](https://github.com/jaymac22/ledger-service/actions/workflows/ci.yml/badge.svg)](https://github.com/jaymac22/ledger-service/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4-6db33f)
![Kafka](https://img.shields.io/badge/Kafka-event--driven-231f20)

A **double-entry ledger** for moving money between accounts, built the way payment systems
have to be built: every transfer is atomic, retries are safe, concurrent transfers can't
deadlock or overdraw an account, and every outcome is published to Kafka exactly as it
was committed.

[**Live dashboard demo →**](https://jaymac22.github.io/ledger-dashboard/) (Angular UI running against an in-browser copy of this ledger)

![Ledger dashboard](docs/dashboard.png)

## What makes it interesting

| Problem | How it's solved |
|---|---|
| **Money must never be created or destroyed** | Double-entry: each transfer writes one `DEBIT` and one `CREDIT`. Deposits come from per-currency *system* accounts, so every currency always sums to **zero**. `GET /api/reconciliation` proves it. |
| **Clients retry on timeouts** | Every write requires an `Idempotency-Key`. A replay returns the original result (`200` + `Idempotent-Replayed: true`). Reusing a key with a different body returns `409`. A `UNIQUE` constraint settles races between concurrent duplicates. |
| **Concurrent transfers between the same accounts** | `SELECT … FOR UPDATE` on both accounts, **always in ascending-id order**, so A→B and B→A can't deadlock. A DB `CHECK` constraint backs up the no-overdraft rule. |
| **"Did the event go out?" (dual-write problem)** | **Transactional outbox**: the event row commits in the same transaction as the balances. A relay publishes to Kafka with `FOR UPDATE SKIP LOCKED`, so multiple instances can relay in parallel safely. |
| **Floating-point money bugs** | Amounts are `long` minor units (cents), and `Math.addExact` throws on overflow. |
| **Operability** | RFC 9457 problem+json errors, OpenAPI/Swagger UI, Prometheus metrics (`ledger.transfers`, `ledger.outbox.backlog`), health probes, virtual threads. |

## Architecture

```mermaid
flowchart LR
    C[Client / ledger-dashboard] -->|POST /api/transfers<br/>Idempotency-Key| API[REST API]
    API --> TS[TransferService]
    TS -->|"one DB transaction:<br/>lock accounts (ordered) → transfer row →<br/>2 ledger entries → outbox event"| PG[(PostgreSQL)]
    PUB[OutboxPublisher<br/>FOR UPDATE SKIP LOCKED] -->|poll| PG
    PUB -->|key = transferId| K[[Kafka<br/>ledger.transfer-events]]
    K --> D1[Notifications]
    K --> D2[Analytics / fraud]
```

### Transfer flow

```mermaid
sequenceDiagram
    participant C as Client
    participant S as TransferService
    participant DB as PostgreSQL
    C->>S: transfer(key, A→B, 25.00)
    S->>DB: find transfer by key
    alt key already used
        DB-->>S: existing transfer
        S-->>C: original result (replayed)
    else new key
        S->>DB: SELECT … FOR UPDATE (min(A,B), then max(A,B))
        S->>DB: INSERT transfer (unique key)
        S->>DB: UPDATE balances, INSERT DEBIT + CREDIT
        S->>DB: INSERT outbox_event
        S->>DB: COMMIT
        S-->>C: 201 Created
    end
```

## Run it

```bash
docker compose up --build
```

| URL | What |
|---|---|
| http://localhost:8080/swagger-ui.html | Interactive API docs |
| http://localhost:8080/api/reconciliation | Ledger invariant check |
| http://localhost:8081 | Kafka UI: watch `ledger.transfer-events` |
| http://localhost:8080/actuator/prometheus | Metrics |

The `demo` profile seeds five accounts and about 60 transfers, some of which bounce for
insufficient funds. The [ledger-dashboard](https://github.com/jaymac22/ledger-dashboard) UI runs against this data.

### Try it with curl

```bash
# open two accounts
A=$(curl -s localhost:8080/api/accounts -H 'Content-Type: application/json' \
      -d '{"ownerName":"Alice","currency":"USD"}' | jq -r .id)
B=$(curl -s localhost:8080/api/accounts -H 'Content-Type: application/json' \
      -d '{"ownerName":"Bob","currency":"USD"}' | jq -r .id)

# deposit $100.00 (amounts are in cents)
curl -s localhost:8080/api/accounts/$A/deposits -H 'Idempotency-Key: dep-1' \
     -H 'Content-Type: application/json' -d '{"amount":10000}' | jq .status

# transfer $25.00, then send the exact same request again
for i in 1 2; do
  curl -si localhost:8080/api/transfers -H 'Idempotency-Key: rent-nov' \
       -H 'Content-Type: application/json' \
       -d "{\"sourceAccountId\":\"$A\",\"destinationAccountId\":\"$B\",\"amount\":2500,\"currency\":\"USD\"}" \
       | grep -E 'HTTP/|Idempotent-Replayed'
done
# HTTP/1.1 201 / Idempotent-Replayed: false
# HTTP/1.1 200 / Idempotent-Replayed: true   <- money moved once

curl -s localhost:8080/api/reconciliation | jq
# { "balanced": true, "totals": [{"currency":"USD","total":0}, ...], "accountsWithDrift": 0, ... }
```

## API

| Method | Path | Notes |
|---|---|---|
| `POST` | `/api/accounts` | Open a customer account (`USD`, `EUR`, `GBP`) |
| `GET` | `/api/accounts` | List customer accounts |
| `GET` | `/api/accounts/{id}` | Balance and details |
| `GET` | `/api/accounts/{id}/entries?page&size` | Statement, newest first |
| `POST` | `/api/accounts/{id}/deposits` | Requires `Idempotency-Key` |
| `POST` | `/api/transfers` | Requires `Idempotency-Key`. Returns `201` completed, `200` replay, `422` rejected, `409` key reuse |
| `GET` | `/api/transfers/{id}` | Transfer with its ledger entries |
| `GET` | `/api/transfers?accountId&limit` | Recent transfers |
| `GET` | `/api/reconciliation` | Invariant report |

## Tests

```bash
gradle test   # JDK 21 + Gradle 8.14; needs Docker (Testcontainers starts Postgres 16 and Kafka 3.8)
```

- **`ConcurrencyIT`**: 400 random transfers across 4 accounts on 32 threads, in both
  directions. Asserts that the total is conserved, no balance goes negative, no deadlocks occur, and
  reconciliation is clean. It also fires 20 simultaneous requests with the **same** key and asserts
  that exactly one transfer happens.
- **`TransferApiIT`**: HTTP semantics for idempotent replay, key conflicts, insufficient
  funds, cross-currency refusals and missing headers.
- **`OutboxKafkaIT`**: consumes from a real broker and checks that completed and rejected events arrive.
- Unit tests for the domain model (overflow, overdraft, request fingerprinting).

## Design notes and trade-offs

- **Pessimistic vs. optimistic locking.** Transfers on a hot account would thrash under
  optimistic retries. Ordered row locks keep contention predictable, and the `@Version` column still
  guards accidental lost updates.
- **Stored balance plus entries.** Reads are O(1), the entries are the audit trail, and the reconciliation
  query detects drift between the two.
- **At-least-once events.** The relay can re-send a batch if it crashes after the Kafka ack but before
  commit. Each event carries a stable `eventId` header so consumers can de-duplicate.
- **Rejected transfers are persisted.** A bounced payment is a business fact. Replays return the same
  `422`, and downstream systems receive a `TransferRejected` event.

### What I'd add next
Multi-currency FX transfers with a quote step, holds/authorisations (two-phase capture), outbox
row archival, and a Kafka consumer that builds a read model for statements.

## Tech
Java 21 · Spring Boot 3.4 · Spring Data JPA / Hibernate 6 · PostgreSQL 16 · Flyway · Spring Kafka ·
Testcontainers · JUnit 5 · AssertJ · Awaitility · Micrometer/Prometheus · springdoc-openapi · Docker · GitHub Actions
