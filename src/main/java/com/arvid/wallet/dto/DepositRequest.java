package com.arvid.wallet.dto;

public record DepositRequest(
        String currency,
        long amount,
        String idempotencyKey) {
}
