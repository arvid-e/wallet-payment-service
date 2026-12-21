package com.arvid.wallet.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.arvid.wallet.dto.DepositRequest;
import com.arvid.wallet.dto.TransactionData;
import com.arvid.wallet.dto.TransferRequest;
import com.arvid.wallet.dto.WithdrawRequest;
import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.AccountType;
import com.arvid.wallet.entity.EntryType;
import com.arvid.wallet.entity.LedgerEntry;
import com.arvid.wallet.entity.SystemAccountCode;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.entity.TransactionStatus;
import com.arvid.wallet.entity.TransactionType;
import com.arvid.wallet.entity.User;
import com.arvid.wallet.exception.AccountNotFoundException;
import com.arvid.wallet.exception.InsufficientBalanceException;
import com.arvid.wallet.exception.UserNotFoundException;
import com.arvid.wallet.repository.AccountRepository;
import com.arvid.wallet.repository.LedgerEntryRepository;
import com.arvid.wallet.repository.TransactionRepository;
import com.arvid.wallet.repository.UserRepository;

import jakarta.transaction.Transactional;

@Service
public class TransactionService {
    AccountRepository accountRepo;
    UserRepository userRepo;
    TransactionRepository transactionRepo;
    LedgerEntryRepository ledgerEntryRepo;

    public TransactionService(TransactionRepository transactionRepo,
            UserRepository userRepo,
            LedgerEntryRepository ledgerEntryRepo,
            AccountRepository accountRepo) {
        this.transactionRepo = transactionRepo;
        this.accountRepo = accountRepo;
        this.userRepo = userRepo;
        this.ledgerEntryRepo = ledgerEntryRepo;
    }

    private void validateTransferRequest(TransferRequest req) {
        if (req.amount() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (req.idempotencyKey() == null) {
            throw new IllegalArgumentException("Idempotency key is not set");
        }
        if (req.toUserEmail() == null) {
            throw new IllegalArgumentException("Email is not set");
        }
    }

    private void validateDepositRequest(DepositRequest req) {
        if (req.amount() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (req.currency() == null) {
            throw new IllegalArgumentException("Currency is not set");
        }
        if (req.idempotencyKey() == null) {
            throw new IllegalArgumentException("Idempotency key is not set");
        }
    }

    private void validateWithdrawtRequest(WithdrawRequest req) {
        if (req.amount() <= 0) {
            throw new IllegalArgumentException("Amount must be greater than zero");
        }
        if (req.currency() == null) {
            throw new IllegalArgumentException("Currency is not set");
        }
        if (req.idempotencyKey() == null) {
            throw new IllegalArgumentException("Idempotency key is not set");
        }
    }

    private Account getSystemAccountFor(String currency) {
        return accountRepo.findByCodeAndCurrency(SystemAccountCode.EXTERNAL, currency)
                .orElseThrow(() -> new AccountNotFoundException("System account not found"));
    }

    private Account getAccountFromEmailAndCurrency(String email, String currency) {
        User user = userRepo.findByEmail(email)
                .orElseThrow(() -> new UserNotFoundException("User not found for " + email));
        return accountRepo.findByUserIdAndCurrency(user.getId(), currency)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Account not found for " + email + " + " + currency));
    }

    // Must be called within a transaction
    private Transaction process(TransactionData data) {
        UUID firstId = data.fromAccountId().compareTo(data.toAccountId()) > 0 ? data.fromAccountId()
                : data.toAccountId();
        UUID secondId = firstId.equals(data.fromAccountId()) ? data.toAccountId() : data.fromAccountId();

        if (data.fromAccountId().equals(data.toAccountId())) {
            throw new IllegalArgumentException("Sender and receiver cannot be the same");
        }
        // Lock both accounts for update
        Account first = accountRepo.findForUpdateById(firstId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + firstId));
        Account second = accountRepo.findForUpdateById(secondId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found for " + secondId));

        Account from = first.getId().equals(data.fromAccountId()) ? first : second;
        Account to = from == first ? second : first;

        UUID initiator = data.type() == TransactionType.TRANSFER || data.type() == TransactionType.WITHDRAW
                ? from.getId()
                : to.getId();
        Optional<Transaction> existing = transactionRepo.findByInitiatorAccountIdAndIdempotencyKey(initiator,
                data.idempotencyKey());
        if (existing.isPresent()) {
            // Return existing transaction with the provided idempotency key
            return existing.get();
        }

        if (from.getAccountType() != AccountType.SYSTEM && from.getBalance() < data.amount()) {
            throw new InsufficientBalanceException("Not enough balance");
        }

        Transaction transaction = new Transaction(data.type(), initiator, data.currency(),
                data.idempotencyKey());
        transaction.setTransactionStatus(TransactionStatus.COMPLETED);
        transactionRepo.save(transaction);

        LedgerEntry debit = new LedgerEntry(transaction, EntryType.DEBIT, data.amount(), from.getId());
        LedgerEntry credit = new LedgerEntry(transaction, EntryType.CREDIT, data.amount(), to.getId());

        ledgerEntryRepo.save(debit);
        ledgerEntryRepo.save(credit);

        if (from.getAccountType() != AccountType.SYSTEM) {
            from.subtractBalance(data.amount());
        }
        if (to.getAccountType() != AccountType.SYSTEM) {
            to.addBalance(data.amount());
        }

        return transaction;
    }

    @Transactional
    public Transaction transfer(UUID fromUserId, TransferRequest req) {
        validateTransferRequest(req);

        UUID fromAccountId = accountRepo.findAccountIdByUserIdAndCurrency(fromUserId, req.currency())
                .orElseThrow(() -> new AccountNotFoundException("User account not found for sender"));
        UUID toAccountId = accountRepo.findAccountIdByEmailAndCurrency(req.toUserEmail(), req.currency())
                .orElseThrow(() -> new AccountNotFoundException("User account not found for receiver"));

        TransactionData data = new TransactionData(
                TransactionType.TRANSFER,
                fromAccountId,
                toAccountId,
                req.currency(),
                req.amount(),
                req.idempotencyKey());
        return process(data);
    }

    @Transactional
    public Transaction deposit(UUID toUserId, DepositRequest req) {
        validateDepositRequest(req);

        Account systemAccount = getSystemAccountFor(req.currency());
        UUID toAccountId = accountRepo.findAccountIdByUserIdAndCurrency(toUserId, req.currency())
                .orElseThrow(() -> new AccountNotFoundException("User account not found"));

        TransactionData data = new TransactionData(
                TransactionType.DEPOSIT,
                systemAccount.getId(),
                toAccountId,
                req.currency(),
                req.amount(),
                req.idempotencyKey());
        return process(data);
    }

    @Transactional
    public Transaction withdraw(UUID fromUserId, WithdrawRequest req) {
        validateWithdrawtRequest(req);

        Account systemAccount = accountRepo.findByCodeAndCurrency(SystemAccountCode.EXTERNAL, req.currency())
                .orElseThrow(() -> new AccountNotFoundException("System account not found"));
        UUID fromAccountId = accountRepo.findAccountIdByUserIdAndCurrency(fromUserId, req.currency())
                .orElseThrow(() -> new AccountNotFoundException("User account not found"));

        TransactionData data = new TransactionData(
                TransactionType.WITHDRAW,
                fromAccountId,
                systemAccount.getId(),
                req.currency(),
                req.amount(),
                req.idempotencyKey());

        return process(data);
    }
}
