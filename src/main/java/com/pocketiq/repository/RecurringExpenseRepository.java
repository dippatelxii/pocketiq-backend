package com.pocketiq.repository;

import com.pocketiq.entity.RecurringExpense;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Lookups always include the owner's user id, so another student's record is never returned. */
public interface RecurringExpenseRepository extends JpaRepository<RecurringExpense, Long> {

    List<RecurringExpense> findByStudentProfileUserIdOrderByIdAsc(Long userId);

    Optional<RecurringExpense> findByIdAndStudentProfileUserId(Long id, Long userId);
}
