package com.pocketiq.dto;

import com.pocketiq.enums.ExpenseCategory;

import java.math.BigDecimal;

/** A suggested monthly cut to one category's variable spending. */
public record BudgetCut(
        ExpenseCategory category,
        BigDecimal currentMonthly,
        BigDecimal cutPerMonth,
        BigDecimal suggestedMonthly
) {
}
