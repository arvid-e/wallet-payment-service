package com.arvid.wallet.entity;

import java.util.UUID;

public record TransferRequest(
        TransactionType type,
        UUID fromAccountId,
        UUID toAccountId,
        long amount,
        String currency,
        String idempotencyKey) {
}
