package com.ledgerflow.service;

import com.ledgerflow.model.Account;
import com.ledgerflow.model.LedgerEntry;
import com.ledgerflow.model.LedgerEntry.EntryType;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class LedgerService {
    public record TransferResult(String transactionId, String status, long amountCents, boolean idempotentReplay) {}

    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final Map<String, TransferResult> idempotencyStore = new ConcurrentHashMap<>();
    private final List<LedgerEntry> journal = new CopyOnWriteArrayList<>();

    public Account createAccount(String id, String owner, String currency, long initialBalanceCents) {
        Account account = new Account(id, owner, currency, initialBalanceCents);
        if (accounts.putIfAbsent(id, account) != null) {
            throw new IllegalArgumentException("Account already exists: " + id);
        }
        return account;
    }

    public Account getAccount(String id) {
        Account acc = accounts.get(id);
        if (acc == null) throw new NoSuchElementException("Account not found: " + id);
        return acc;
    }

    public TransferResult transfer(String idempotencyKey, String fromId, String toId, long amountCents) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency key required");
        }
        if (fromId.equals(toId)) {
            throw new IllegalArgumentException("Cannot transfer to the same account");
        }
        if (amountCents <= 0) {
            throw new IllegalArgumentException("Transfer amount must be positive");
        }

        TransferResult existing = idempotencyStore.get(idempotencyKey);
        if (existing != null) {
            return new TransferResult(existing.transactionId(), existing.status(), existing.amountCents(), true);
        }

        Account from = getAccount(fromId);
        Account to = getAccount(toId);
        if (!from.currency().equals(to.currency())) {
            throw new IllegalArgumentException("Currency mismatch: " + from.currency() + " vs " + to.currency());
        }

        // Deterministic lock ordering prevents deadlocks under concurrent transfers
        Account first = fromId.compareTo(toId) < 0 ? from : to;
        Account second = first == from ? to : from;

        first.lock().lock();
        second.lock().lock();
        try {
            TransferResult doubleCheck = idempotencyStore.get(idempotencyKey);
            if (doubleCheck != null) {
                return new TransferResult(doubleCheck.transactionId(), doubleCheck.status(), doubleCheck.amountCents(), true);
            }

            from.debit(amountCents);
            to.credit(amountCents);

            String txId = "tx-" + UUID.randomUUID().toString().substring(0, 8);
            Instant now = Instant.now();
            journal.add(new LedgerEntry(UUID.randomUUID().toString(), txId, fromId, EntryType.DEBIT, amountCents, from.currency(), now));
            journal.add(new LedgerEntry(UUID.randomUUID().toString(), txId, toId, EntryType.CREDIT, amountCents, to.currency(), now));

            TransferResult result = new TransferResult(txId, "SETTLED", amountCents, false);
            idempotencyStore.put(idempotencyKey, result);
            return result;
        } finally {
            second.lock().unlock();
            first.lock().unlock();
        }
    }

    public List<LedgerEntry> getJournal() {
        return Collections.unmodifiableList(journal);
    }

    public boolean verifyDoubleEntryInvariant() {
        long debits = journal.stream().filter(e -> e.type() == EntryType.DEBIT).mapToLong(LedgerEntry::amountCents).sum();
        long credits = journal.stream().filter(e -> e.type() == EntryType.CREDIT).mapToLong(LedgerEntry::amountCents).sum();
        return debits == credits;
    }
}
