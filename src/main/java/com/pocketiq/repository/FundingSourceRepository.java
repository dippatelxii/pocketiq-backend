package com.pocketiq.repository;

import com.pocketiq.entity.FundingSource;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/** Lookups always include the owner's user id, so another student's record is never returned. */
public interface FundingSourceRepository extends JpaRepository<FundingSource, Long> {

    List<FundingSource> findByStudentProfileUserIdOrderByIdAsc(Long userId);

    Optional<FundingSource> findByIdAndStudentProfileUserId(Long id, Long userId);
}
