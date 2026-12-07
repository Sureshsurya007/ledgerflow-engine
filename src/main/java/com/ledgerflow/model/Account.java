package com.ledgerflow.model;

import java.util.concurrent.locks.ReentrantLock;

public final class Account {
    private final String id;
    private final String owner;
    private final String currency;
    private long balanceCents;
    private final ReentrantLock lock = new ReentrantLock();

    public Account(String id, String owner, String currency, long initialBalanceCents) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Account id required");
        if (initialBalanceCents < 0) throw new IllegalArgumentException("Initial balance cannot be negative");
        this.id = id;
        this.owner = owner;
        this.currency = currency;
        this.balanceCents = initialBalanceCents;
    }

    public String id() { return id; }
    public String owner() { return owner; }
    public String currency() { return currency; }
    public ReentrantLock lock() { return lock; }

    public long balanceCents() {
        lock.lock();
        try {
            return balanceCents;
        } finally {
            lock.unlock();
        }
    }

    public void debit(long amountCents) {
        if (balanceCents < amountCents) {
            throw new IllegalStateException("Insufficient funds in account " + id);
        }
        balanceCents -= amountCents;
    }

    public void credit(long amountCents) {
        balanceCents += amountCents;
    }
}
