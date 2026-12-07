# LedgerFlow Engine (Java 21)

A thread-safe, double-entry financial ledger and idempotent payment settlement engine built with Java 21, Virtual Threads (Project Loom), deterministic lock ordering, and zero external dependencies.

## Key Engineering Highlights

- **Double-Entry Accounting**: Every transfer writes balanced `DEBIT` and `CREDIT` journal entries (`sum(debits) == sum(credits)`).
- **Idempotency Keys**: Replaying a request with the same `idempotencyKey` safely returns the original result without double-charging.
- **Deadlock-Free Concurrency**: Acquires account `ReentrantLock`s in canonical ID order (`compareTo`).
- **Java 21 Virtual Threads**: Built-in `HttpServer` backed by `Executors.newVirtualThreadPerTaskExecutor()`.

## Compile & Run Tests

```bash
mkdir -p out
javac -d out src/main/java/com/ledgerflow/model/*.java src/main/java/com/ledgerflow/service/*.java src/main/java/com/ledgerflow/api/*.java src/test/java/com/ledgerflow/*.java
java -cp out com.ledgerflow.LedgerEngineTest
```

## Run HTTP Server

```bash
java -cp out com.ledgerflow.api.LedgerHttpServer
```
