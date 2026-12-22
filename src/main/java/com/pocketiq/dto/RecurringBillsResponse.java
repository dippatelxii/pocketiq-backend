package com.pocketiq.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Bills found in the student's statements, most expensive first.
 * untrackedMonthly adds up, per average month, the bills the student has not typed in yet:
 * money the budget is currently missing.
 */
public record RecurringBillsResponse(
        List<DetectedBill> bills,
        BigDecimal untrackedMonthly,
        int transactionsAnalysed,
        int transfersExcluded,
        List<String> notes
) {
}
