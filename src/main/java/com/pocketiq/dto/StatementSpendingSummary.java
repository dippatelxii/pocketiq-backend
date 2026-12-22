package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Average monthly money in and out, measured from the student's uploaded statements, with
 * transfers between their own accounts and duplicated rows left out. Categories are ordered from
 * most to least spent. from and to are null when no statements are uploaded.
 */
public record StatementSpendingSummary(
        LocalDate from,
        LocalDate to,
        int daysCovered,
        BigDecimal monthlyIncome,
        BigDecimal monthlySpending,
        List<CategoryAverage> categories,
        int transfersExcluded,
        int duplicatesRemoved,
        List<String> notes
) {
}
