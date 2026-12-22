package com.pocketiq.parser.persistence;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record StatementHistoryItem(
        Long id,
        String bankCode,
        BigDecimal openingBalance,
        BigDecimal totalDeposits,
        BigDecimal totalWithdrawals,
        BigDecimal closingBalance,
        String parseStatus,
        String warnings,
        int skippedActivityRows,
        Instant uploadedAt,
        int transactionCount,
        List<TransactionItem> transactions
) {
    public record TransactionItem(
            Long id,
            LocalDate date,
            String description,
            BigDecimal withdrawals,
            BigDecimal deposits,
            BigDecimal balance,
            String category,
            String categorySource,
            boolean excludedFromSpending
    ) {}
}
