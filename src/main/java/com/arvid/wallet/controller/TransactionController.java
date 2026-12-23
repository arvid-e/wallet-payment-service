package com.arvid.wallet.controller;

import java.util.UUID;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.arvid.wallet.dto.DepositRequest;
import com.arvid.wallet.dto.TransferRequest;
import com.arvid.wallet.dto.WithdrawRequest;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.service.TransactionService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/transaction")
public class TransactionController {
    TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @PostMapping("/deposit")
    public Transaction deposit(
            @RequestHeader("X-User-Id") UUID toUserId,
            @Valid @RequestBody DepositRequest req) {

        return transactionService.deposit(toUserId, req);
    }

    @PostMapping("/withdraw")
    public Transaction withdraw(
            @RequestHeader("X-User-Id") UUID fromUserId,
            @Valid @RequestBody WithdrawRequest req) {

        return transactionService.withdraw(fromUserId, req);
    }

    @PostMapping("/transfer")
    public Transaction transfer(
            @RequestHeader("X-User-Id") UUID fromUserId,
            @Valid @RequestBody TransferRequest req) {

        return transactionService.transfer(fromUserId, req);
    }
}
