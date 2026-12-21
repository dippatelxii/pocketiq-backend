package com.pocketiq.repository;

import com.pocketiq.entity.UpcomingPayment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Lookups always include the owner's user id, so another student's record is never returned. */
public interface UpcomingPaymentRepository extends JpaRepository<UpcomingPayment, Long> {

    List<UpcomingPayment> findByStudentProfileUserIdOrderByIdAsc(Long userId);

    Optional<UpcomingPayment> findByIdAndStudentProfileUserId(Long id, Long userId);
}
