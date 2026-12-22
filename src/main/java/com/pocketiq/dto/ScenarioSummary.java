package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One scenario's outcome in a comparison. endingBalanceChange is measured against the baseline;
 * monthlySaving and remainingShortfall come from the scenario's re-budgeting plan.
 */
public record ScenarioSummary(
        String name,
        BigDecimal endingBalance,
        BigDecimal endingBalanceChange,
        BigDecimal lowestBalance,
        LocalDate runsOutOn,
        BigDecimal shortfall,
        BigDecimal monthlySaving,
        BigDecimal remainingShortfall
) {
}
