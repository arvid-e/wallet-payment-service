package com.arvid.wallet.dto;

import java.util.UUID;

import com.arvid.wallet.entity.TransactionType;

public record TransactionData(
        TransactionType type,
        UUID fromAccountId,
        UUID toAccountId,
        String currency,
        long amount,
        String idempotencyKey) {
}
