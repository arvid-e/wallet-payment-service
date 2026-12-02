package com.arvid.wallet.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.arvid.wallet.entity.Account;
import com.arvid.wallet.entity.SystemAccountCode;

import jakarta.persistence.LockModeType;

import java.util.Optional;
import java.util.UUID;

public interface AccountRepository extends JpaRepository<Account, UUID> {
  @Lock (LockModeType.PESSIMISTIC_WRITE)
  Optional<Account> findForUpdateByUserIdAndCurrency(UUID userId, String currency);
  
  Optional<Account> findByUserIdAndCurrency(UUID userId, String currency);

  Optional<Account> findByCodeAndCurrency(SystemAccountCode code, String currency);
}