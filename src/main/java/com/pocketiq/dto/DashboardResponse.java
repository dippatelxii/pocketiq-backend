
package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record DashboardResponse(
        StudentSummary student,
        List<AccountItem> accounts,
        List<CurrencyTotal> balancesByCurrency,
        List<FundingItem> fundingSources,
        List<ExpenseItem> recurringExpenses,
        List<PaymentItem> upcomingPayments,
        List<CurrencyTotal> monthlyExpenseTotals,
        List<CurrencyTotal> recurringIncomeTotals
) {
    public record StudentSummary(
            String firstName,
            String lastName,
            String institutionName,
            String programName,
            String financialGoal,
            String reviewFrequency
    ) {}

    public record AccountItem(
            Long id,
            String accountName,
            String institutionName,
            String accountType,
            BigDecimal balance,
            String currency,
            LocalDate balanceUpdatedAt
    ) {}

    public record FundingItem(
            Long id,
            String name,
            String sourceType,
            BigDecimal amount,
            String currency,
            String frequency,
            boolean recurring,
            LocalDate nextExpectedDate
    ) {}

    public record ExpenseItem(
            Long id,
            String name,
            String category,
            BigDecimal amount,
            String currency,
            String frequency,
            String expenseType,
            LocalDate nextDueDate
    ) {}

    public record PaymentItem(
            Long id,
            String name,
            BigDecimal amount,
            String currency,
            LocalDate dueDate,
            boolean paid
    ) {}

    public record CurrencyTotal(
            String currency,
            BigDecimal amount
    ) {}
}
