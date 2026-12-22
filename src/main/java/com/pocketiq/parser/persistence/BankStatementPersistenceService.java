package com.pocketiq.parser.persistence;

import com.pocketiq.parser.model.ParsedBankStatement;
import com.pocketiq.parser.model.TransactionActivity;
import com.pocketiq.parser.persistence.entity.BankStatementEntity;
import com.pocketiq.parser.persistence.entity.BankStatementTransactionEntity;
import com.pocketiq.parser.persistence.repository.BankStatementRepository;
import com.pocketiq.parser.persistence.repository.BankStatementTransactionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class BankStatementPersistenceService {

    private final BankStatementRepository statementRepository;
    private final BankStatementTransactionRepository transactionRepository;

    public BankStatementPersistenceService(
            BankStatementRepository statementRepository,
            BankStatementTransactionRepository transactionRepository
    ) {
        this.statementRepository = statementRepository;
        this.transactionRepository = transactionRepository;
    }

    public boolean isDuplicate(String userId, String fileHash) {
        return statementRepository.existsByUserIdAndFileHash(userId, fileHash);
    }

    @Transactional(rollbackFor = Exception.class)
    public SavedStatementSummary insertParsedStatement(
            ParsedBankStatement parsed,
            String userId,
            String username,
            String fileHash
    ) {
        if (parsed == null) {
            throw new IllegalArgumentException("Parsed statement cannot be null");
        }
        if (userId == null || userId.isBlank() || username == null || username.isBlank()) {
            throw new IllegalArgumentException("Authenticated userId and username are required");
        }

        BankStatementEntity statement = new BankStatementEntity();
        statement.setUserId(userId);
        statement.setUsername(username);
        statement.setBankCode(parsed.getBank().getCode());
        statement.setFileHash(fileHash);
        statement.setOpeningBalance(parsed.getOpeningBalanceResult().value());
        statement.setTotalDeposits(parsed.getTotalDepositsResult().value());
        statement.setTotalWithdrawals(parsed.getTotalWithdrawalsResult().value());
        statement.setClosingBalance(parsed.getClosingBalanceResult().value());
        statement.setParseStatus(parsed.getStatus().name());
        String warningsJoined = String.join(",", parsed.getWarnings());
        statement.setSkippedSteps(warningsJoined.length() > 500 ? warningsJoined.substring(0, 500) : warningsJoined);
        statement.setSkippedActivityRows(parsed.getSkippedActivityRows());

        BankStatementEntity savedStatement = statementRepository.save(statement);

        List<BankStatementTransactionEntity> rows = new ArrayList<>();
        for (TransactionActivity tx : parsed.getTransactions()) {
            if (tx == null) {
                continue;
            }
            BankStatementTransactionEntity row = new BankStatementTransactionEntity();
            row.setStatement(savedStatement);
            row.setUserId(userId);
            row.setUsername(username);
            row.setTxDate(tx.date());
            row.setDescription(tx.description());
            row.setWithdrawals(tx.withdrawals());
            row.setDeposits(tx.deposits());
            row.setBalance(tx.balance());
            rows.add(row);
        }

        if (!rows.isEmpty()) {
            transactionRepository.saveAll(rows);
        }

        return new SavedStatementSummary(
                true,
                savedStatement.getId(),
                parsed.getBank().getCode(),
                parsed.getStatus().name(),
                rows.size(),
                parsed.getSkippedActivityRows(),
                parsed.getWarnings()
        );
    }
}