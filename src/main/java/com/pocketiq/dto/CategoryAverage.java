package com.pocketiq.dto;

import com.pocketiq.enums.ExpenseCategory;

import java.math.BigDecimal;

/** What one category cost in the statements: in total, and spread over an average month. */
public record CategoryAverage(
        ExpenseCategory category,
        BigDecimal monthlyAverage,
        BigDecimal totalSpent,
        int transactionCount,
        BigDecimal sharePercent
) {
}
