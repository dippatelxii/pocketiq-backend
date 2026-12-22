package com.pocketiq.dto;

import com.pocketiq.enums.ExpenseCategory;

import java.math.BigDecimal;

/**
 * What one category costs in an average month, split into fixed and variable spending.
 * sharePercent is this category's part of all monthly spending, to one decimal place.
 */
public record CategorySpending(
        ExpenseCategory category,
        BigDecimal monthlyAmount,
        BigDecimal fixedAmount,
        BigDecimal variableAmount,
        BigDecimal sharePercent
) {
}
