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
    private final com.pocketiq.parser.persistence.rules.CategorizationRuleRepository ruleRepository;

    public BankStatementPersistenceService(
            BankStatementRepository statementRepository,
            BankStatementTransactionRepository transactionRepository,
            com.pocketiq.parser.persistence.rules.CategorizationRuleRepository ruleRepository
    ) {
        this.statementRepository = statementRepository;
        this.transactionRepository = transactionRepository;
        this.ruleRepository = ruleRepository;
    }

    private String autoCategory(String d) {
        if (d.matches(".*(rent|landlord|property management).*")) return "RENT";
        if (d.matches(".*(grocery|groceries|walmart|no frills|food basics|metro|loblaws|sobeys|multi-food|dollarama).*")) return "GROCERIES";
        if (d.matches(".*(uber|lyft|transit|bus|taxi|gas station|esso|shell).*")) return "TRANSPORTATION";
        if (d.matches(".*(phone|wireless|rogers|bell|telus|fido|freedom mobile).*")) return "PHONE";
        if (d.matches(".*(internet|hydro|utility).*")) return "UTILITIES";
        if (d.matches(".*(tuition|university|college).*")) return "OTHER";
        return "OTHER";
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
            String description = tx.description() == null ? "" : tx.description().toLowerCase(java.util.Locale.ROOT);
            row.setCategory(autoCategory(description));
            row.setCategorySource("AUTO");
            for (var rule : ruleRepository.findByUserIdOrderByCreatedAtDesc(userId)) {
                if (description.contains(rule.getKeyword().toLowerCase(java.util.Locale.ROOT))) {
                    row.setCategory(rule.getCategory());
                    row.setCategorySource("RULE");
                    break;
                }
            }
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