package com.arvid.wallet.dto;

public record TransferRequest(
        String toUserEmail,
        String currency,
        long amount,
        String idempotencyKey) {
}