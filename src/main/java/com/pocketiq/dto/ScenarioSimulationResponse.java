package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ScenarioSimulationResponse(
        String title,
        BigDecimal scenarioAmount,
        String currency,
        LocalDate projectionStart,
        LocalDate projectionEnd,
        BigDecimal startingAccessibleBalance,
        BigDecimal protectedReserve,
        List<String> dataWarnings,
        List<SpendingAssumption> spendingAssumptions,
        List<Plan> plans
) {
    public record SpendingAssumption(
            String category,
            BigDecimal plannedMonthly,
            BigDecimal observedMonthlyAverage,
            BigDecimal fixedMonthly,
            BigDecimal suggestedVariableMonthly,
            BigDecimal selectedVariableMonthly,
            int transactionCount,
            String source
    ) {}

    public record Plan(
            String id,
            String name,
            String explanation,
            int variableExpenseReductionPercent,
            BigDecimal estimatedMonthlySavings,
            BigDecimal balanceOnDueDate,
            BigDecimal lowestProjectedBalance,
            LocalDate lowestBalanceDate,
            BigDecimal endingProjectedBalance,
            BigDecimal reserveShortfall,
            boolean staysAboveReserve,
            boolean avoidsNegativeBalance,
            List<String> insights,
            List<VariableExpenseAdjustment> variableExpenseAdjustments,
            List<TimelinePoint> timeline
    ) {}

    public record VariableExpenseAdjustment(
            String category,
            BigDecimal currentMonthlyAmount,
            BigDecimal adjustedMonthlyAmount,
            BigDecimal monthlySavings
    ) {}

    public record TimelinePoint(
            LocalDate date,
            String description,
            String kind,
            BigDecimal amount,
            BigDecimal projectedBalance
    ) {}
}
