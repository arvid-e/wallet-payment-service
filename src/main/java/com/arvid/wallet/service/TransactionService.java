package com.arvid.wallet.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.EntryType;
import com.arvid.wallet.entity.LedgerEntry;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.entity.TransactionStatus;
import com.arvid.wallet.entity.TransactionType;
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
    public Transaction transfer(UUID fromUserId, UUID toUserId, long amount, String currency, String idempotencyKey) {
        if (fromUserId.equals(toUserId)) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same");
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }

        UUID firstId = fromUserId.compareTo(toUserId) > 0 ? fromUserId : toUserId;
        UUID secondId = firstId.equals(fromUserId) ? toUserId : fromUserId;

        Account first = accountRepo.findForUpdateByUserIdAndCurrency(firstId, currency)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + firstId));
        Account second = accountRepo.findForUpdateByUserIdAndCurrency(secondId, currency)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + secondId));

        Account from = first.getUserId().equals(fromUserId) ? first : second;
        Account to = from == first ? second : first;

        // Return existing transaction with the provided idempotency key
        Optional<Transaction> existing = transactionRepo.findByUserIdAndIdempotencyKey(from.getUserId(),
                idempotencyKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        if (from.getBalance() < amount) {
            throw new InsufficientBalanceException("Not enough balance");
        }

        Transaction transaction = new Transaction(TransactionType.TRANSFER, currency, idempotencyKey, fromUserId);
        transaction.setTransactionStatus(TransactionStatus.COMPLETED);
        transactionRepo.save(transaction);

        LedgerEntry debit = new LedgerEntry(transaction, EntryType.DEBIT, amount, from.getId());
        LedgerEntry credit = new LedgerEntry(transaction, EntryType.CREDIT, amount, to.getId());

        ledgerEntryRepo.save(debit);
        ledgerEntryRepo.save(credit);

        from.subtractBalance(amount);
        to.addBalance(amount);

        return transaction;
    }
}
