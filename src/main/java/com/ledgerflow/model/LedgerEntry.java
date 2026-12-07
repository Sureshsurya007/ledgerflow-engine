package com.ledgerflow.model;

import java.time.Instant;

public record LedgerEntry(
    String entryId,
    String transactionId,
    String accountId,
    EntryType type,
    long amountCents,
    String currency,
    Instant createdAt
) {
    public enum EntryType { DEBIT, CREDIT }
}
