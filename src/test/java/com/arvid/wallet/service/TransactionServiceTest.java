package com.arvid.wallet.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.arvid.wallet.TestcontainersConfig;
import com.arvid.wallet.dto.DepositRequest;
import com.arvid.wallet.dto.TransferRequest;
import com.arvid.wallet.dto.WithdrawRequest;
import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.entity.TransactionStatus;
import com.arvid.wallet.entity.TransactionType;
import com.arvid.wallet.entity.User;
import com.arvid.wallet.exception.InsufficientBalanceException;
import com.arvid.wallet.repository.AccountRepository;
import com.arvid.wallet.repository.LedgerEntryRepository;
import com.arvid.wallet.repository.TransactionRepository;
import com.arvid.wallet.repository.UserRepository;

@SpringBootTest
@Import(TestcontainersConfig.class)
public class TransactionServiceTest {
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    AccountRepository accountRepository;
    @Autowired
    TransactionRepository transactionRepository;
    @Autowired
    LedgerEntryRepository ledgerEntryRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    TransactionService transactionService;
    @Autowired
    RegisterService registerService;

    String user1Email = "test1@test.com";
    String user2Email = "test2@test.com";
    String currency = "JPY";
    String idempotencyKey = "123";

    @BeforeEach
    public void createAccounts() {

        // register two account, get their account id
        registerService.register(user1Email, "test123");
        registerService.register(user2Email, "test123");
        User user1 = userRepository.findByEmail(user1Email).orElseThrow();
        User user2 = userRepository.findByEmail(user2Email).orElseThrow();
        Account account1 = accountRepository.findByUserIdAndCurrency(user1.getId(), currency).orElseThrow();
        Account account2 = accountRepository.findByUserIdAndCurrency(user2.getId(), currency).orElseThrow();

        long account1Balance = 800;
        account1.addBalance(account1Balance);

        long account2Balance = 100;
        account2.addBalance(account2Balance);

        accountRepository.save(account1);
        accountRepository.save(account2);
    }

    @AfterEach
    public void cleanup() {
        jdbc.execute("TRUNCATE ledger_entries, transactions RESTART IDENTITY CASCADE");
        jdbc.execute("DELETE FROM accounts WHERE account_type = 'USER'");
        jdbc.execute("UPDATE accounts SET balance = 0 WHERE account_type = 'SYSTEM'");
        jdbc.execute("DELETE FROM users");
    }

    @Test
    public void transferDebitsAndCreditsCorrectly() {
        // Arrange
        long amount = 500;

        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        User toUser = userRepository.findByEmail(user2Email).orElseThrow();
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();
        Account toAccount = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow();

        long initialFromUserBalance = fromAccount.getBalance();
        long initialToUserBalance = toAccount.getBalance();
        TransactionType type = TransactionType.TRANSFER;

        TransferRequest request = new TransferRequest(user2Email, currency, amount,
                idempotencyKey);

        // Act
        Transaction result = transactionService.transfer(fromUser.getId(), request);

        long resultFromUserAccountBalance = accountRepository.findById(fromAccount.getId()).orElseThrow().getBalance();
        long resultToUserAccountBalance = accountRepository.findById(toAccount.getId()).orElseThrow().getBalance();

        // Assert
        long expectedFromUserBalance = initialFromUserBalance - amount;
        long expectedToUserBalance = initialToUserBalance + amount;
        assertEquals(expectedFromUserBalance, resultFromUserAccountBalance);
        assertEquals(expectedToUserBalance, resultToUserAccountBalance);
        assertEquals(TransactionStatus.COMPLETED, result.getTransactionStatus());
        assertEquals(TransactionType.TRANSFER, result.getTransactionType());
    }

    @Test
    public void depositDebitsAndCreditsCorrectly() {
        // Arrange
        long amount = 500;
        User toUser = userRepository.findByEmail(user1Email).orElseThrow();
        Account toAccount = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow();
        long initial = toAccount.getBalance();

        DepositRequest req = new DepositRequest(currency, amount, idempotencyKey);

        // Act
        Transaction result = transactionService.deposit(toUser.getId(), req);

        // Assert
        long expectedInitial = 800;
        long expectedActual = expectedInitial + amount;
        long actual = accountRepository.findById(toAccount.getId()).orElseThrow().getBalance();
        TransactionType expectedType = TransactionType.DEPOSIT;

        assertEquals(expectedInitial, initial);
        assertEquals(expectedActual, actual);
        assertEquals(expectedType, result.getTransactionType());
    }

    @Test
    public void withdrawDebitsAndCreditsCorrectly() {
        // Arrange
        long amount = 500;
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();
        long initial = fromAccount.getBalance();

        WithdrawRequest req = new WithdrawRequest(currency, amount, idempotencyKey);

        // Act
        Transaction result = transactionService.withdraw(fromUser.getId(), req);

        // Assert
        long expectedInitial = 800;
        long expectedActual = expectedInitial - amount;
        long actual = accountRepository.findById(fromAccount.getId()).orElseThrow().getBalance();
        TransactionType expectedType = TransactionType.WITHDRAW;

        assertEquals(expectedInitial, initial);
        assertEquals(expectedActual, actual);
        assertEquals(expectedType, result.getTransactionType());
    }

    @Test
    public void cannotWithdrawWithInsufficientBalance() {
        // Arrange
        long amount = 1000;
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        // Account has 800 balance
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();

        WithdrawRequest req = new WithdrawRequest(currency, amount, idempotencyKey);

        // Act and Assert
        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.withdraw(fromUser.getId(), req));
    }

    @Test
    public void cannotTranferWithInsufficientBalance() {
        // Arrange
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow(); // Has 800 balance
        User toUser = userRepository.findByEmail(user2Email).orElseThrow(); // Has 100 balance
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();
        Account toAccount = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow();

        long amount = 1000;

        TransferRequest request = new TransferRequest(user2Email, currency, amount, idempotencyKey);
        // Act
        // Assert
        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.transfer(fromUser.getId(), request));

    }

    @Test
    public void cannotDepositZeroOrLess() {
        // Arrange
        User user = userRepository.findByEmail(user1Email).orElseThrow(); // Has 800 balance
        Account account = accountRepository.findByUserIdAndCurrency(user.getId(), currency).orElseThrow();

        DepositRequest zeroReq = new DepositRequest(currency, 0, idempotencyKey);
        DepositRequest negativeReq = new DepositRequest(currency, 0, idempotencyKey);

        // Act
        // Assert
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.deposit(account.getId(), zeroReq));
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.deposit(account.getId(), negativeReq));
    }

    @Test
    public void cannotTransferZeroOrLess() {
        // Arrange
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow(); // Has 800 balance
        User toUser = userRepository.findByEmail(user2Email).orElseThrow(); // Has 100 balance
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();
        Account toAccount = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow();

        TransactionType type = TransactionType.TRANSFER;
        long amountZero = 0;
        long amountNegative = -1;

        TransferRequest zeroReq = new TransferRequest(user2Email, currency, 0, idempotencyKey);
        TransferRequest negativeReq = new TransferRequest(user2Email, currency, -1, idempotencyKey);

        // Act
        // Assert
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(fromUser.getId(), zeroReq));
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(fromUser.getId(), negativeReq));
    }

    @Test
    public void cannotTransferToSelf() {
        // Arrange
        User user = userRepository.findByEmail(user1Email).orElseThrow();
        Account account = accountRepository.findByUserIdAndCurrency(user.getId(), currency).orElseThrow();
        TransactionType type = TransactionType.TRANSFER;
        long amount = 500;

        TransferRequest request = new TransferRequest(user1Email, currency, amount,
                idempotencyKey);

        // Act
        // Assert
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(user.getId(), request));

    }

    @Test
    public void secondTransferWithSameIdempotencyKeyDoesNotTranferTwice() {
        // Arrange
        long amount = 500;

        User fromUser = userRepository.findByEmail(user1Email).orElseThrow(); // Has 800 balance
        User toUser = userRepository.findByEmail(user2Email).orElseThrow(); // Has 100 balance
        Account fromAccount = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency).orElseThrow();
        Account toAccount = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow();

        long initialFromBalance = fromAccount.getBalance();
        long initialToBalance = toAccount.getBalance();

        TransferRequest request = new TransferRequest(user2Email, currency, amount,
                idempotencyKey);

        // Act
        Transaction firstTransaction = transactionService.transfer(fromUser.getId(), request);
        Transaction secondTransaction = transactionService.transfer(fromUser.getId(), request);

        long fromAccountBalance = accountRepository.findById(fromAccount.getId()).orElseThrow()
                .getBalance();
        long toAccountBalance = accountRepository.findById(toAccount.getId()).orElseThrow()
                .getBalance();

        // Assert
        long expectedFromBalance = initialFromBalance - amount;
        long expectedToBalance = initialToBalance + amount;
        assertEquals(expectedFromBalance, fromAccountBalance);
        assertEquals(expectedToBalance, toAccountBalance);
        assertEquals(firstTransaction.getId(), secondTransaction.getId());
    }
}
