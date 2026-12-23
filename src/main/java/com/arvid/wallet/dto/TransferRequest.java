package com.arvid.wallet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
        @NotBlank String toUserEmail,
        @NotBlank String currency,
        @NotNull @Positive Long amount,
        @NotBlank String idempotencyKey) {
}