package com.arvid.wallet.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.arvid.wallet.TestcontainersConfig;
import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.Transaction;
import com.arvid.wallet.entity.TransactionStatus;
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
        jdbc.execute("TRUNCATE ledger_entries, transactions, accounts, users RESTART IDENTITY CASCADE");
    }

    @Test
    public void transactionDebitsAndCreditsCorrectly() {
        // Arrange
        String idempotencyKey = "123";
        long amount = 500;

        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        User toUser = userRepository.findByEmail(user2Email).orElseThrow();

        long initialFromUserBalance = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency)
                .orElseThrow()
                .getBalance();
        long initialToUserBalance = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow()
                .getBalance();

        // Act
        Transaction result = transactionService.transfer(fromUser.getId(), toUser.getId(), amount, currency,
                idempotencyKey);

        long debitedFromUserBalance = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency)
                .orElseThrow()
                .getBalance();
        long creditedToUserBalance = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow()
                .getBalance();

        // Assert
        long expectedFromUserBalance = initialFromUserBalance - amount;
        long expectedToUserBalance = initialToUserBalance + amount;
        assertEquals(expectedFromUserBalance, debitedFromUserBalance);
        assertEquals(expectedToUserBalance, creditedToUserBalance);
        assertEquals(TransactionStatus.COMPLETED, result.getTransactionStatus());
    }

    @Test
    public void cannotTranferWithInsufficientBalance() {
        // Arrange
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow(); // Has 800 balance
        User toUser = userRepository.findByEmail(user2Email).orElseThrow(); // Has 100 balance

        // Act
        // Assert
        assertThrows(InsufficientBalanceException.class,
                () -> transactionService.transfer(fromUser.getId(), toUser.getId(), 1000, currency, "123"));

    }

    @Test
    public void cannotTransferZeroOrLess() {
        // Arrange
        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        User toUser = userRepository.findByEmail(user2Email).orElseThrow();

        // Act
        // Assert
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(fromUser.getId(), toUser.getId(), 0, currency, "123"));
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(fromUser.getId(), toUser.getId(), -1, currency, "123"));
    }

    @Test
    public void cannotTransferToSelf() {
        // Arrange
        User user = userRepository.findByEmail(user1Email).orElseThrow();

        // Act
        // Assert
        assertThrows(IllegalArgumentException.class,
                () -> transactionService.transfer(user.getId(), user.getId(), 500, currency, "123"));

    }

    @Test
    public void twoTranfersWithSameIdempotencyKeyDoesNotTranferTwice() {
        // Arrange
        String idempotencyKey = "123";
        long amount = 500;

        User fromUser = userRepository.findByEmail(user1Email).orElseThrow();
        User toUser = userRepository.findByEmail(user2Email).orElseThrow();

        long initialFromBalance = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency)
                .orElseThrow()
                .getBalance();
        long initialToBalance = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency)
                .orElseThrow()
                .getBalance();

        // Act
        Transaction firstTransaction = transactionService.transfer(fromUser.getId(), toUser.getId(), amount, currency,
                idempotencyKey);

        Transaction secondTransaction = transactionService.transfer(fromUser.getId(), toUser.getId(), amount, currency,
                idempotencyKey);

        long debitedFromUserBalance = accountRepository.findByUserIdAndCurrency(fromUser.getId(), currency)
                .orElseThrow()
                .getBalance();
        long creditedToUserBalance = accountRepository.findByUserIdAndCurrency(toUser.getId(), currency).orElseThrow()
                .getBalance();

        // Assert
        long expectedFromBalance = initialFromBalance - amount;
        long expectedToBalance = initialToBalance + amount;
        assertEquals(expectedFromBalance, debitedFromUserBalance);
        assertEquals(expectedToBalance, creditedToUserBalance);
        assertEquals(firstTransaction.getId(), secondTransaction.getId());
    }
}
