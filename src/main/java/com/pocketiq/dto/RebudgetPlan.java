package com.pocketiq.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * How the student could cover a scenario's shortfall by spending less on variable expenses.
 * projection is the scenario re-run with the cuts, so the plan is checked, not just estimated;
 * remainingShortfall is what the cuts cannot cover and has to come from somewhere else.
 * steps describes the plan in plain sentences, in the order the student should read them.
 */
public record RebudgetPlan(
        BigDecimal shortfall,
        BigDecimal monthlySaving,
        List<BudgetCut> cuts,
        BigDecimal remainingShortfall,
        Projection projection,
        List<String> steps
) {
}
