package com.pocketiq.parser.insights;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record StatementInsightsResponse(
        boolean hasData,
        List<StatementOption> availableStatements,
        StatementMeta statement,
        CashFlowSummary cashFlow,
        ReconciliationCheck reconciliation,
        BalanceTrajectory balanceTrajectory,
        IncomeBreakdown incomeBreakdown,
        List<PaymentTypeBreakdown> spendingByType,
        ExtremeTransactions extremes,
        ConcentrationSummary concentration,
        BurnRateSummary burnRate,
        List<RecurringCounterparty> recurringCounterparties,
        ActivityCadence activityCadence
) {
    public static StatementInsightsResponse empty() {
        return new StatementInsightsResponse(
                false, List.of(), null, null, null, null, null,
                List.of(), null, null, null, List.of(), null
        );
    }

    public record StatementOption(
            Long statementId,
            String bankCode,
            String status,
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal closingBalance
    ) {}

    public record StatementMeta(
            Long statementId,
            String bankCode,
            String status,
            LocalDate periodStart,
            LocalDate periodEnd,
            int totalTransactions,
            int depositCount,
            int withdrawalCount
    ) {}

    public record CashFlowSummary(
            BigDecimal totalDeposits,
            BigDecimal totalWithdrawals,
            BigDecimal netCashFlow,
            BigDecimal savingsRatePct
    ) {}

    public record ReconciliationCheck(
            boolean canReconcile,
            Boolean reconciled,
            BigDecimal statementOpeningBalance,
            BigDecimal statementClosingBalance,
            BigDecimal calculatedClosingBalance,
            BigDecimal variance
    ) {}

    public record BalancePoint(
            LocalDate date,
            BigDecimal balance
    ) {}

    public record BalanceTrajectory(
            BigDecimal openingBalance,
            BigDecimal closingBalance,
            BigDecimal highBalance,
            LocalDate highDate,
            BigDecimal lowBalance,
            LocalDate lowDate,
            BigDecimal netBalanceChange,
            List<BalancePoint> dailySeries
    ) {}

    public record IncomeGroup(
            String label,
            int count,
            BigDecimal total,
            BigDecimal average,
            BigDecimal sharePct
    ) {}

    public record IncomeBreakdown(
            IncomeGroup payrollOrRecurring,
            IncomeGroup otherDeposits
    ) {}

    public record PaymentTypeBreakdown(
            String type,
            int count,
            BigDecimal total,
            BigDecimal sharePct
    ) {}

    public record TransactionHighlight(
            LocalDate date,
            String description,
            BigDecimal amount,
            BigDecimal sharePct
    ) {}

    public record ExtremeTransactions(
            TransactionHighlight largestDeposit,
            TransactionHighlight largestWithdrawal
    ) {}

    public record ConcentrationSummary(
            BigDecimal top3WithdrawalsTotal,
            BigDecimal top3WithdrawalsSharePct,
            LocalDate peakSpendDate,
            BigDecimal peakSpendAmount,
            int peakSpendCount,
            BigDecimal peakSpendSharePct
    ) {}

    public record BurnRateSummary(
            long periodDays,
            BigDecimal avgDailySpend,
            BigDecimal avgWithdrawalSize,
            BigDecimal inflowToOutflowRatio,
            Integer estimatedRunwayDays
    ) {}

    public record RecurringCounterparty(
            String name,
            int count,
            BigDecimal totalAmount,
            BigDecimal averageAmount
    ) {}

    public record DailyCashFlow(
            LocalDate date,
            BigDecimal deposits,
            BigDecimal withdrawals,
            BigDecimal net
    ) {}

    public record ActivityCadence(
            int activeDays,
            int spendDays,
            int depositDays,
            int noSpendDays,
            LocalDate biggestGainDate,
            BigDecimal biggestGainAmount,
            LocalDate biggestDropDate,
            BigDecimal biggestDropAmount,
            List<DailyCashFlow> dailySeries
    ) {}
}