package com.ledgerflow;

import com.ledgerflow.service.LedgerService;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class LedgerEngineTest {
    public static void main(String[] args) throws Exception {
        testDoubleEntryAndIdempotency();
        testOverdraftRejected();
        testConcurrentTransfersPreserveTotalBalance();
        System.out.println("ALL LEDGERFLOW TESTS PASSED (3/3)");
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static void testDoubleEntryAndIdempotency() {
        LedgerService ledger = new LedgerService();
        ledger.createAccount("A", "Alice", "USD", 10_000);
        ledger.createAccount("B", "Bob", "USD", 5_000);

        var r1 = ledger.transfer("key-1", "A", "B", 2_500);
        var r2 = ledger.transfer("key-1", "A", "B", 2_500);

        assertTrue(!r1.idempotentReplay(), "First transfer should not be replay");
        assertTrue(r2.idempotentReplay(), "Second transfer with same key must be replay");
        assertTrue(ledger.getAccount("A").balanceCents() == 7_500, "Account A balance mismatch");
        assertTrue(ledger.getAccount("B").balanceCents() == 7_500, "Account B balance mismatch");
        assertTrue(ledger.verifyDoubleEntryInvariant(), "Double-entry invariant violated");
    }

    private static void testOverdraftRejected() {
        LedgerService ledger = new LedgerService();
        ledger.createAccount("A", "Alice", "USD", 1_000);
        ledger.createAccount("B", "Bob", "USD", 0);

        boolean threw = false;
        try {
            ledger.transfer("key-overdraft", "A", "B", 2_000);
        } catch (IllegalStateException expected) {
            threw = true;
        }
        assertTrue(threw, "Expected overdraft to throw IllegalStateException");
        assertTrue(ledger.getAccount("A").balanceCents() == 1_000, "Balance mutated on failed transfer");
    }

    private static void testConcurrentTransfersPreserveTotalBalance() throws Exception {
        LedgerService ledger = new LedgerService();
        ledger.createAccount("A", "Alice", "USD", 100_000);
        ledger.createAccount("B", "Bob", "USD", 100_000);

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> {
                    if (idx % 2 == 0) {
                        ledger.transfer("k-" + idx, "A", "B", 100);
                    } else {
                        ledger.transfer("k-" + idx, "B", "A", 100);
                    }
                }));
            }
            for (Future<?> f : futures) f.get();
        }

        long total = ledger.getAccount("A").balanceCents() + ledger.getAccount("B").balanceCents();
        assertTrue(total == 200_000, "Total system balance must be conserved: " + total);
        assertTrue(ledger.verifyDoubleEntryInvariant(), "Double-entry invariant failed under concurrency");
    }
}
