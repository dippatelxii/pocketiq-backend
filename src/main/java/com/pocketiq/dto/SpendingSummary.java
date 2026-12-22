package com.pocketiq.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * The student's spending in an average month, in CAD. Categories are ordered from most to least
 * expensive. Variable spending is what re-budgeting can suggest cutting back on.
 */
public record SpendingSummary(
        BigDecimal totalMonthly,
        BigDecimal fixedMonthly,
        BigDecimal variableMonthly,
        List<CategorySpending> categories,
        List<String> notes
) {
}
