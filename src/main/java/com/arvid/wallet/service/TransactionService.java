package com.arvid.wallet.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.AccountType;
import com.arvid.wallet.entity.EntryType;
import com.arvid.wallet.entity.LedgerEntry;
import com.arvid.wallet.entity.SystemAccountCode;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.entity.TransactionStatus;
import com.arvid.wallet.entity.TransactionType;
import com.arvid.wallet.entity.TransferRequest;
import com.arvid.wallet.exception.AccountNotFoundException;
import com.arvid.wallet.exception.InsufficientBalanceException;
import com.arvid.wallet.repository.AccountRepository;
import com.arvid.wallet.repository.LedgerEntryRepository;
import com.arvid.wallet.repository.TransactionRepository;

import jakarta.transaction.Transactional;

@Service
public class TransactionService {
    AccountRepository accountRepo;
    TransactionRepository transactionRepo;
    LedgerEntryRepository ledgerEntryRepo;

    public TransactionService(TransactionRepository transactionRepo,
            LedgerEntryRepository ledgerEntryRepo,
            AccountRepository accountRepo) {
        this.transactionRepo = transactionRepo;
        this.accountRepo = accountRepo;
        this.ledgerEntryRepo = ledgerEntryRepo;
    }

    @Transactional
    public Transaction transfer(TransferRequest request) {
        if (request.fromAccountId() == null) {
            throw new IllegalArgumentException("Sender account ID is null");
        }
        if (request.toAccountId() == null) {
            throw new IllegalArgumentException("Receiver account ID is null");
        }
        if (request.fromAccountId().equals(request.toAccountId())) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same");
        }
        if (request.amount() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }

        UUID firstId = request.fromAccountId().compareTo(request.toAccountId()) > 0 ? request.fromAccountId()
                : request.toAccountId();
        UUID secondId = firstId.equals(request.fromAccountId()) ? request.toAccountId() : request.fromAccountId();

        Account first = accountRepo.findForUpdateById(firstId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + firstId));
        Account second = accountRepo.findForUpdateById(secondId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + secondId));

        Account from = first.getId().equals(request.fromAccountId()) ? first : second;
        Account to = from == first ? second : first;

        UUID initiator = request.type() == TransactionType.TRANSFER || request.type() == TransactionType.WITHDRAW
                ? from.getId()
                : to.getId();
        // Return existing transaction with the provided idempotency key
        // Look up the account who started the transaction, not source account
        Optional<Transaction> existing = transactionRepo.findByInitiatorAccountIdAndIdempotencyKey(initiator,
                request.idempotencyKey());
        if (existing.isPresent()) {
            return existing.get();
        }

        if (from.getAccountType() != AccountType.SYSTEM && from.getBalance() < request.amount()) {
            throw new InsufficientBalanceException("Not enough balance");
        }

        Transaction transaction = new Transaction(request.type(), initiator, request.currency(),
                request.idempotencyKey());
        transaction.setTransactionStatus(TransactionStatus.COMPLETED);
        transactionRepo.save(transaction);

        LedgerEntry debit = new LedgerEntry(transaction, EntryType.DEBIT, request.amount(), from.getId());
        LedgerEntry credit = new LedgerEntry(transaction, EntryType.CREDIT, request.amount(), to.getId());

        ledgerEntryRepo.save(debit);
        ledgerEntryRepo.save(credit);

        if (from.getAccountType() != AccountType.SYSTEM) {
            from.subtractBalance(request.amount());
        }
        if (to.getAccountType() != AccountType.SYSTEM) {
            to.addBalance(request.amount());
        }

        return transaction;
    }

    @Transactional
    public Transaction deposit(UUID toAccountId, long amount, String currency, String idempotencyKey) {
        Account systemAccount = accountRepo.findByCodeAndCurrency(SystemAccountCode.EXTERNAL, currency).orElseThrow();
        UUID systemAccountId = systemAccount.getId();

        TransferRequest depositRequest = new TransferRequest(
                TransactionType.DEPOSIT,
                systemAccountId,
                toAccountId,
                amount,
                currency,
                idempotencyKey);

        return transfer(depositRequest);
    }

    @Transactional
    public Transaction withdraw(UUID fromAccountId, long amount, String currency, String idempotencyKey) {
        Account systemAccount = accountRepo.findByCodeAndCurrency(SystemAccountCode.EXTERNAL, currency).orElseThrow();
        UUID systemAccountId = systemAccount.getId();

        TransferRequest withdrawRequest = new TransferRequest(
                TransactionType.WITHDRAW,
                fromAccountId,
                systemAccountId,
                amount,
                currency,
                idempotencyKey);

        return transfer(withdrawRequest);
    }
}
