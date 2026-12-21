package com.arvid.wallet.dto;

public record WithdrawRequest(
        String currency,
        long amount,
        String idempotencyKey) {
}