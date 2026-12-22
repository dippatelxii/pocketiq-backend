package com.pocketiq.parser.persistence.repository;

import com.pocketiq.parser.persistence.entity.BankStatementTransactionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BankStatementTransactionRepository extends JpaRepository<BankStatementTransactionEntity, Long> {
    List<BankStatementTransactionEntity> findByStatementIdAndUserIdOrderByTxDateAsc(Long statementId, String userId);
    List<BankStatementTransactionEntity> findByUserIdOrderByTxDateAsc(String userId);
}
