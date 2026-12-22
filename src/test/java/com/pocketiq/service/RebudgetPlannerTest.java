package com.pocketiq.service;

import com.pocketiq.dto.BudgetCut;
import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.RebudgetPlan;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.pocketiq.service.SpendingAnalyzerTest.expense;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Each test starts with $1000.00 on January 1, 2027 and a fee on March 15. The cuts start on
 * January 1 and repeat monthly, so three of them land before the fee.
 */
class RebudgetPlannerTest {

    private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 4, 30);
    private static final LocalDate FEE_DAY = LocalDate.of(2027, 3, 15);

    private final CashFlowProjector projector = new CashFlowProjector();
    private final SpendingAnalyzer analyzer = new SpendingAnalyzer();
    private final RebudgetPlanner planner = new RebudgetPlanner(projector);

    @Test
    void cutsVariableSpendingEnoughToCoverTheShortfall() {
        // 300 short on March 15, spread over 3 months: 100 a month, exactly the 25% limit on 400
        RebudgetPlan plan = plan("1300.00", variable(ExpenseCategory.GROCERIES, "400.00"));

        assertThat(plan.shortfall()).isEqualByComparingTo("300.00");
        assertThat(plan.monthlySaving()).isEqualByComparingTo("100.00");
        assertThat(plan.cuts()).singleElement().satisfies(cut -> {
            assertThat(cut.category()).isEqualTo(ExpenseCategory.GROCERIES);
            assertThat(cut.currentMonthly()).isEqualByComparingTo("400.00");
            assertThat(cut.cutPerMonth()).isEqualByComparingTo("100.00");
            assertThat(cut.suggestedMonthly()).isEqualByComparingTo("300.00");
        });
        assertThat(plan.remainingShortfall()).isEqualByComparingTo("0.00");
        assertThat(plan.projection().lowestBalance()).isEqualByComparingTo("0.00");
        assertThat(plan.projection().endingBalance()).isEqualByComparingTo("100.00");
        assertThat(plan.steps()).containsExactly(
                "Spend $100.00 less on groceries each month, from $400.00 to $300.00",
                "With these cuts the balance stays at or above $0.00 until 2027-04-30");
    }

    @Test
    void splitsTheSavingInProportionToSpending() {
        // 180 short over 3 months is 60 a month: 45 from groceries (300) and 15 from subscriptions (100)
        RebudgetPlan plan = plan("1180.00",
                variable(ExpenseCategory.GROCERIES, "300.00"),
                variable(ExpenseCategory.SUBSCRIPTIONS, "100.00"));

        assertThat(plan.cuts()).extracting(BudgetCut::category)
                .containsExactly(ExpenseCategory.GROCERIES, ExpenseCategory.SUBSCRIPTIONS);
        assertThat(plan.cuts().get(0).cutPerMonth()).isEqualByComparingTo("45.00");
        assertThat(plan.cuts().get(1).cutPerMonth()).isEqualByComparingTo("15.00");
        assertThat(plan.monthlySaving()).isEqualByComparingTo("60.00");
        assertThat(plan.remainingShortfall()).isEqualByComparingTo("0.00");
    }

    @Test
    void neverCutsMoreThanAQuarterAndReportsWhatIsLeft() {
        // 100 a month is needed, but a quarter of 200 is 50: 150 is saved by March 15, so 150 is still missing
        RebudgetPlan plan = plan("1300.00", variable(ExpenseCategory.GROCERIES, "200.00"));

        assertThat(plan.cuts().get(0).cutPerMonth()).isEqualByComparingTo("50.00");
        assertThat(plan.remainingShortfall()).isEqualByComparingTo("150.00");
        assertThat(plan.projection().runsOutOn()).isEqualTo(FEE_DAY);
        assertThat(plan.steps()).last().isEqualTo(
                "Find another $150.00 by 2027-03-15, for example from extra work hours, family support or by moving a payment date");
    }

    @Test
    void neverCutsFixedCosts() {
        RebudgetPlan plan = plan("1300.00",
                expense(ExpenseCategory.RENT, "850.00", ExpenseFrequency.MONTHLY, ExpenseType.FIXED));

        assertThat(plan.cuts()).isEmpty();
        assertThat(plan.remainingShortfall()).isEqualByComparingTo("300.00");
        assertThat(plan.steps()).first()
                .isEqualTo("None of your expenses are marked as variable, so there is no spending to cut back on");
    }

    @Test
    void suggestsNothingWhenThereIsNoShortfall() {
        RebudgetPlan plan = plan("900.00", variable(ExpenseCategory.GROCERIES, "400.00"));

        assertThat(plan.cuts()).isEmpty();
        assertThat(plan.shortfall()).isEqualByComparingTo("0.00");
        assertThat(plan.steps()).containsExactly("No changes are needed: the balance stays at or above $0.00 until 2027-04-30");
    }

    @Test
    void countsTheMonthlyCutsBeforeTheLowestPoint() {
        assertThat(RebudgetPlanner.monthsUntil(FROM, FROM)).isEqualTo(1);
        assertThat(RebudgetPlanner.monthsUntil(FROM, FEE_DAY)).isEqualTo(3);
        assertThat(RebudgetPlanner.monthsUntil(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28))).isEqualTo(2);
    }

    private RebudgetPlan plan(String fee, RecurringExpense... expenses) {
        List<ForecastItem> items = List.of(ForecastItem.of(FEE_DAY, "Fee increase", new BigDecimal(fee).negate(), null, true));
        Projection scenario = projector.project(new BigDecimal("1000.00"), items, FROM, TO);
        return planner.plan(scenario, items, analyzer.summarize(List.of(expenses)));
    }

    private static RecurringExpense variable(ExpenseCategory category, String monthly) {
        return expense(category, monthly, ExpenseFrequency.MONTHLY, ExpenseType.VARIABLE);
    }
}
