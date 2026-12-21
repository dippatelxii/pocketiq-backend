package com.pocketiq.repository;

import com.pocketiq.entity.BankAccount;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Lookups always include the owner's user id, so another student's record is never returned. */
public interface BankAccountRepository extends JpaRepository<BankAccount, Long> {

    List<BankAccount> findByStudentProfileUserIdOrderByIdAsc(Long userId);

    Optional<BankAccount> findByIdAndStudentProfileUserId(Long id, Long userId);
}
