package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ScenarioComparisonResponse(
        boolean hasStatementData,
        LocalDate periodStart,
        LocalDate periodEnd,
        int monthsCovered,
        int coveredDays,
        int transactionsReviewed,
        int spendingTransactions,
        int excludedTransfers,
        int excludedDuplicateRows,
        int excludedNonActivityRows,
        BigDecimal totalActualSpending,
        List<CategoryComparison> categories,
        List<String> notes
) {
    public record CategoryComparison(
            String category,
            BigDecimal plannedMonthly,
            BigDecimal actualTotal,
            BigDecimal actualMonthlyAverage,
            BigDecimal monthlyVariance,
            int transactionCount,
            BigDecimal upcomingDueAmount,
            LocalDate upcomingDueDate,
            String comparisonStatus,
            List<TransactionDetail> transactions
    ) {}

    public record TransactionDetail(
            LocalDate date,
            String description,
            BigDecimal amount,
            String bank
    ) {}
}
