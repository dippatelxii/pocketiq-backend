package com.pocketiq.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Both futures side by side: without the changes (baseline) and with them, plus a plan for covering
 * any shortfall the changes cause.
 * notes lists saved records the projection had to skip or assume something about, so the student
 * can see exactly what the numbers are based on.
 */
public record ScenarioResult(
        Projection baseline,
        Projection withChanges,
        BigDecimal endingBalanceChange,
        BigDecimal shortfall,
        RebudgetPlan rebudget,
        List<String> notes
) {
}
