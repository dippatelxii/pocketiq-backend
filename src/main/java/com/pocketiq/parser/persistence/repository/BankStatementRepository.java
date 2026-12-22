package com.pocketiq.parser.persistence.repository;

import com.pocketiq.parser.persistence.entity.BankStatementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BankStatementRepository extends JpaRepository<BankStatementEntity, Long> {
    List<BankStatementEntity> findByUserIdOrderByCreatedAtDesc(String userId);
    boolean existsByUserIdAndFileHash(String userId, String fileHash);
}