package com.arvid.wallet.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.arvid.wallet.dto.DepositRequest;
import com.arvid.wallet.dto.TransferRequest;
import com.arvid.wallet.dto.WithdrawRequest;
import com.arvid.wallet.exception.InsufficientBalanceException;
import com.arvid.wallet.exception.SameAccountTransferException;
import com.arvid.wallet.service.TransactionService;

@WebMvcTest(TransactionController.class)
public class TransactionControllerTest {
    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    TransactionService transactionService;

    UUID userId = UUID.randomUUID();

    @Test
    public void transferReturnsConflictWhenBalanceIsInsufficient() throws Exception {
        // Arrange
        when(transactionService.transfer(any(), any())).thenThrow(new InsufficientBalanceException("details"));
        String body = """
                {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Insufficient balance"));
    }

    @Test
    public void transferReturnsUnprocessableContentOnSameAccount() throws Exception {
        // Arrange
        when(transactionService.transfer(any(), any())).thenThrow(new SameAccountTransferException("details"));
        String body = """
                {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Sender and receiver accounts cannot be the same"));
    }

    @Test
    public void transactionReturnsSomethingWentWrongOnInternalException() throws Exception {
        // Arrange
        when(transactionService.transfer(any(), any())).thenThrow(new IllegalStateException("details"));
        String body = """
                {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("Something went wrong"));
    }

    @Test
    public void missingUserIdHeaderIsRejected() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "amount": 500, "currency": "JPY", "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString(("X-User-Id"))));

    }

    @Test
    public void depositAcceptsValidBody() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/deposit")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk());

        verify(transactionService).deposit(userId, new DepositRequest("JPY", 500L, "123"));
    }

    @Test
    public void depositRejectsEmptyCurrency() throws Exception {
        // Arrange
        String body = """
                 {"currency": "", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/deposit")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("currency:"))));
    }

    @Test
    public void depositRejectsInvalidAmount() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": -1, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/deposit")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

    @Test
    public void depositRejectsEmptyIdempotencyKey() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": 500, "idempotencyKey": ""}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/deposit")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("idempotencyKey:"))));
    }

    @Test
    public void depositRejectsMissingAmount() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/deposit")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

    @Test
    public void withdrawAcceptsValidBody() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/withdraw")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk());

        verify(transactionService).withdraw(userId, new WithdrawRequest("JPY", 500L, "123"));
    }

    @Test
    public void withdrawRejectsEmptyCurrency() throws Exception {
        // Arrange
        String body = """
                 {"currency": "", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/withdraw")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("currency:"))));
    }

    @Test
    public void withdrawRejectsInvalidAmount() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": -1, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/withdraw")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

    @Test
    public void withdrawRejectsEmptyIdempotencyKey() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "amount": 500, "idempotencyKey": ""}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/withdraw")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("idempotencyKey:"))));
    }

    @Test
    public void withdrawRejectsMissingAmount() throws Exception {
        // Arrange
        String body = """
                 {"currency": "JPY", "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/withdraw")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

    @Test
    public void transferAcceptsValidBody() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isOk());

        verify(transactionService).transfer(userId, new TransferRequest("test@mail.com", "JPY", 500L, "123"));
    }

    @Test
    public void transferRejectsEmptyToUserEmail() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "", "currency": "JPY", "amount": 500, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("toUserEmail:"))));
    }

    @Test
    public void transferRejectsEmptyCurrency() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "currency": "", "amount": 499, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("currency:"))));
    }

    @Test
    public void transferRejectsInvalidAmount() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 0, "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

    @Test
    public void transferRejectsEmptyIdempotencyKey() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "currency": "JPY", "amount": 500, "idempotencyKey": ""}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("idempotencyKey:"))));
    }

    @Test
    public void transferRejectsMissingAmount() throws Exception {
        // Arrange
        String body = """
                 {"toUserEmail": "test@mail.com", "currency": "JPY", "idempotencyKey": "123"}
                """;

        // Act and Assert
        mockMvc.perform(post("/api/v1/transaction/transfer")
                .header("X-User-Id", userId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors", contains(startsWith("amount:"))));
    }

}
