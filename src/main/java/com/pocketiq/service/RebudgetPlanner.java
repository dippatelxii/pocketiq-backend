package com.pocketiq.service;

import com.pocketiq.dto.BudgetCut;
import com.pocketiq.dto.CategorySpending;
import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.RebudgetPlan;
import com.pocketiq.dto.ScenarioChange;
import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.enums.ChangeType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Suggests how to cover a shortfall by cutting variable spending, then re-runs the projection with
 * those cuts to check them. Fixed costs such as rent are never cut, and no category is cut by more
 * than a quarter, so the suggestions stay realistic. What the cuts cannot cover is reported as a
 * remaining shortfall instead of being hidden.
 *
 * The cuts start today and repeat monthly. The saving needed per month is the shortfall spread
 * over the months before the balance reaches its lowest point, split between categories in
 * proportion to what the student spends on each.
 */
@Component
public class RebudgetPlanner {

    static final BigDecimal MAX_CUT_SHARE = new BigDecimal("0.25");

    private final CashFlowProjector projector;

    public RebudgetPlanner(CashFlowProjector projector) {
        this.projector = projector;
    }

    public RebudgetPlan plan(Projection scenario, List<ForecastItem> scenarioItems, SpendingSummary spending) {
        LocalDate from = scenario.from();
        LocalDate to = scenario.to();
        BigDecimal shortfall = scenario.shortfall(BigDecimal.ZERO);
        BigDecimal none = BigDecimal.ZERO.setScale(2);

        if (shortfall.signum() == 0) {
            return new RebudgetPlan(none, none, List.of(), none, scenario,
                    List.of("No changes are needed: the balance stays at or above $0.00 until " + to));
        }

        LocalDate lowestOn = scenario.lowestBalanceDate() != null ? scenario.lowestBalanceDate() : from;
        BigDecimal needed = shortfall.divide(BigDecimal.valueOf(monthsUntil(from, lowestOn)), 2, RoundingMode.UP);
        List<BudgetCut> cuts = cuts(spending, needed);

        List<String> steps = new ArrayList<>();
        if (cuts.isEmpty()) {
            steps.add("None of your expenses are marked as variable, so there is no spending to cut back on");
            return new RebudgetPlan(shortfall, none, List.of(), shortfall, scenario, withRemaining(steps, shortfall, scenario));
        }

        List<ScenarioChange> savings = new ArrayList<>();
        BigDecimal monthlySaving = none;
        for (BudgetCut cut : cuts) {
            String label = label(cut);
            savings.add(new ScenarioChange(ChangeType.RECURRING_COST_CHANGE, "Spend less on " + label,
                    cut.cutPerMonth().negate(), from, null, cut.category()));
            monthlySaving = monthlySaving.add(cut.cutPerMonth());
            steps.add("Spend " + money(cut.cutPerMonth()) + " less on " + label + " each month, from "
                    + money(cut.currentMonthly()) + " to " + money(cut.suggestedMonthly()));
        }

        List<ForecastItem> planItems = new ArrayList<>(scenarioItems);
        planItems.addAll(projector.changeItems(savings, from, to));
        Projection withCuts = projector.project(scenario.startingBalance(), planItems, from, to);
        BigDecimal remaining = withCuts.shortfall(BigDecimal.ZERO);

        if (remaining.signum() == 0) {
            steps.add("With these cuts the balance stays at or above $0.00 until " + to);
        }
        return new RebudgetPlan(shortfall, monthlySaving, List.copyOf(cuts), remaining, withCuts,
                withRemaining(steps, remaining, withCuts));
    }

    /**
     * Splits the monthly saving between variable categories in proportion to their spending, rounding
     * each share up to the cent so the total is never short, and capping each at MAX_CUT_SHARE.
     */
    private static List<BudgetCut> cuts(SpendingSummary spending, BigDecimal needed) {
        BigDecimal totalVariable = spending.variableMonthly();
        List<BudgetCut> cuts = new ArrayList<>();
        if (totalVariable.signum() <= 0) {
            return cuts;
        }
        for (CategorySpending category : spending.categories()) {
            BigDecimal variable = category.variableAmount();
            if (variable.signum() <= 0) {
                continue;
            }
            BigDecimal cap = variable.multiply(MAX_CUT_SHARE).setScale(2, RoundingMode.DOWN);
            BigDecimal share = needed.multiply(variable).divide(totalVariable, 2, RoundingMode.UP);
            BigDecimal cut = share.min(cap);
            if (cut.signum() > 0) {
                cuts.add(new BudgetCut(category.category(), category.monthlyAmount(), cut,
                        category.monthlyAmount().subtract(cut)));
            }
        }
        return cuts;
    }

    private static List<String> withRemaining(List<String> steps, BigDecimal remaining, Projection projection) {
        if (remaining.signum() > 0) {
            LocalDate by = projection.runsOutOn() != null ? projection.runsOutOn() : projection.lowestBalanceDate();
            steps.add("Find another " + money(remaining) + (by != null ? " by " + by : "")
                    + ", for example from extra work hours, family support or by moving a payment date");
        }
        return List.copyOf(steps);
    }

    /** How many monthly cuts, starting today, happen on or before the given date. Always at least 1. */
    static int monthsUntil(LocalDate from, LocalDate date) {
        int months = 1;
        while (!from.plusMonths(months).isAfter(date)) {
            months++;
        }
        return months;
    }

    private static String label(BudgetCut cut) {
        return cut.category().name().replace('_', ' ').toLowerCase();
    }

    private static String money(BigDecimal amount) {
        return "$" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
