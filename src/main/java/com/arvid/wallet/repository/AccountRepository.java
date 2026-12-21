package com.arvid.wallet.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.AccountType;
import com.arvid.wallet.entity.SystemAccountCode;

import jakarta.persistence.LockModeType;

public interface AccountRepository extends JpaRepository<Account, UUID> {
    @Query(value = """
            SELECT id
            FROM accounts
            WHERE user_id = :user_id AND currency = :currency
            """, nativeQuery = true)
    Optional<UUID> findAccountIdByUserIdAndCurrency(@Param("user_id") UUID userId, @Param("currency") String currency);

    @Query(value = """
            SELECT a.id
            FROM accounts a
            JOIN users u
            ON a.user_id=u.id
            WHERE u.email = :email AND a.currency = :currency
            """, nativeQuery = true)
    Optional<UUID> findAccountIdByEmailAndCurrency(@Param("email") String email, @Param("currency") String currency);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Account> findForUpdateById(UUID id);

    Optional<Account> findByUserIdAndCurrency(UUID userId, String currency);

    Optional<Account> findByCodeAndCurrency(SystemAccountCode code, String currency);

    Optional<Account> findByAccountType(AccountType type);
}