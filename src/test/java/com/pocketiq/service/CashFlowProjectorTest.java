package com.pocketiq.service;

import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.ScenarioChange;
import com.pocketiq.entity.FundingSource;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.entity.UpcomingPayment;
import com.pocketiq.enums.ChangeType;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Plain unit tests: fixed dates and amounts, so every expected number can be checked by hand. */
class CashFlowProjectorTest {

    private static final LocalDate FROM = LocalDate.of(2027, 1, 1);
    private static final LocalDate TO = LocalDate.of(2027, 4, 30);

    private final CashFlowProjector projector = new CashFlowProjector();
    private final List<String> notes = new ArrayList<>();

    // --- Turning saved records into dated items ---

    @Test
    void monthlyExpenseOnTheLastDayKeepsFallingOnMonthEnd() {
        List<ForecastItem> items = baseline(List.of(), List.of(expense("Rent", "850.00", ExpenseFrequency.MONTHLY, date(1, 31))), List.of());

        assertThat(items).extracting(ForecastItem::date)
                .containsExactly(date(1, 31), date(2, 28), date(3, 31), date(4, 30));
        assertThat(items).allSatisfy(item -> {
            assertThat(item.amount()).isEqualByComparingTo("-850.00");
            assertThat(item.category()).isEqualTo(ExpenseCategory.RENT);
            assertThat(item.fromScenario()).isFalse();
        });
    }

    @Test
    void weeklyExpenseWithAPastDueDateOnlyCountsDatesFromToday() {
        // Due every Friday since December 25, 2026: January 1 to April 30, 2027 holds 18 Fridays
        List<ForecastItem> items = baseline(List.of(), List.of(expense("Groceries", "60.00", ExpenseFrequency.WEEKLY, LocalDate.of(2026, 12, 25))), List.of());

        assertThat(items).hasSize(18);
        assertThat(items.get(0).date()).isEqualTo(FROM);
        assertThat(items.get(items.size() - 1).date()).isEqualTo(date(4, 30));
    }

    @Test
    void expenseWithoutADueDateStartsTodayAndIsExplained() {
        List<ForecastItem> items = baseline(List.of(), List.of(expense("Phone", "45.00", ExpenseFrequency.MONTHLY, null)), List.of());

        assertThat(items.get(0).date()).isEqualTo(FROM);
        assertThat(notes).containsExactly("Phone has no due date, so it is assumed to be due from 2027-01-01");
    }

    @Test
    void fundingIsCountedOnceUnlessItHasARegularFrequency() {
        FundingSource gic = funding(FundingSourceType.GIC, null, "2100.00", date(2, 15), false, FundingFrequency.ONE_TIME);
        FundingSource job = funding(FundingSourceType.PART_TIME_JOB, "Campus job", "600.00", date(1, 15), true, FundingFrequency.BIWEEKLY);
        FundingSource family = funding(FundingSourceType.FAMILY_SUPPORT, null, "500.00", date(3, 1), true, FundingFrequency.IRREGULAR);

        List<ForecastItem> items = baseline(List.of(gic, job, family), List.of(), List.of());

        assertThat(items).filteredOn(item -> item.description().equals("GIC")).hasSize(1);
        assertThat(items).filteredOn(item -> item.description().equals("Campus job")).hasSize(8);
        assertThat(items).filteredOn(item -> item.description().equals("Family support")).hasSize(1);
        assertThat(notes).containsExactly("Family support was counted once, on 2027-03-01, because it has no regular frequency");
    }

    @Test
    void leavesOutFundingWithoutADateOrInAnotherCurrency() {
        FundingSource noDate = funding(FundingSourceType.EDUCATION_LOAN, "Loan", "5000.00", null, false, null);
        FundingSource rupees = funding(FundingSourceType.FAMILY_SUPPORT, "From home", "40000.00", date(2, 1), false, null);
        rupees.setCurrency("INR");

        assertThat(baseline(List.of(noDate, rupees), List.of(), List.of())).isEmpty();
        assertThat(notes).containsExactly(
                "Loan was left out because it has no amount or expected date",
                "From home was left out because it is not in CAD");
    }

    @Test
    void unpaidOverduePaymentIsCountedTodayAndPaidOnesAreIgnored() {
        UpcomingPayment overdue = payment("Winter tuition", "8200.75", LocalDate.of(2026, 12, 20), false);
        UpcomingPayment paid = payment("Deposit", "500.00", date(2, 1), true);
        UpcomingPayment later = payment("Summer tuition", "8200.75", date(5, 15), false);

        List<ForecastItem> items = baseline(List.of(), List.of(), List.of(overdue, paid, later));

        assertThat(items).singleElement().satisfies(item -> {
            assertThat(item.date()).isEqualTo(FROM);
            assertThat(item.amount()).isEqualByComparingTo("-8200.75");
        });
        assertThat(notes).containsExactly(
                "Winter tuition was due on 2026-12-20 and is not marked as paid, so it is counted on 2027-01-01");
    }

    // --- Scenario changes ---

    @Test
    void oneOffCostIsMoneyOutOnItsDate() {
        List<ForecastItem> items = projector.changeItems(
                List.of(change(ChangeType.ONE_OFF_COST, "Fee increase", "1200.00", date(1, 5), null)), FROM, TO);

        assertThat(items).singleElement().satisfies(item -> {
            assertThat(item.date()).isEqualTo(date(1, 5));
            assertThat(item.amount()).isEqualByComparingTo("-1200.00");
            assertThat(item.fromScenario()).isTrue();
        });
    }

    @Test
    void recurringChangeRepeatsMonthlyUntilItsEndDate() {
        List<ForecastItem> items = projector.changeItems(
                List.of(change(ChangeType.RECURRING_COST_CHANGE, "Rent increase", "150.00", date(2, 1), date(3, 31))), FROM, TO);

        assertThat(items).extracting(ForecastItem::date).containsExactly(date(2, 1), date(3, 1));
    }

    @Test
    void lowerIncomeIsANegativeIncomeChange() {
        List<ForecastItem> items = projector.changeItems(
                List.of(change(ChangeType.INCOME_CHANGE, "Fewer shifts", "-400.00", date(2, 15), null)), FROM, TO);

        assertThat(items).hasSize(3).allSatisfy(item -> assertThat(item.amount()).isEqualByComparingTo("-400.00"));
    }

    // --- Walking the balance forward ---

    @Test
    void findsTheLowestBalanceAndTheDayMoneyRunsOut() {
        List<ForecastItem> items = List.of(
                ForecastItem.of(date(1, 1), "Rent", new BigDecimal("-850.00"), ExpenseCategory.RENT, false),
                ForecastItem.of(date(1, 15), "Campus job", new BigDecimal("600.00"), null, false),
                ForecastItem.of(date(2, 1), "Rent", new BigDecimal("-850.00"), ExpenseCategory.RENT, false),
                ForecastItem.of(date(2, 10), "Textbooks", new BigDecimal("-300.00"), null, false));

        Projection projection = projector.project(new BigDecimal("1000.00"), items, FROM, TO);

        assertThat(projection.items()).extracting(ForecastItem::balanceAfter)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("150.00"), new BigDecimal("750.00"),
                        new BigDecimal("-100.00"), new BigDecimal("-400.00"));
        assertThat(projection.endingBalance()).isEqualByComparingTo("-400.00");
        assertThat(projection.lowestBalance()).isEqualByComparingTo("-400.00");
        assertThat(projection.lowestBalanceDate()).isEqualTo(date(2, 10));
        assertThat(projection.runsOutOn()).isEqualTo(date(2, 1));
        assertThat(projection.shortfall(BigDecimal.ZERO)).isEqualByComparingTo("400.00");
        assertThat(projection.shortfall(new BigDecimal("200.00"))).isEqualByComparingTo("600.00");
    }

    @Test
    void appliesMoneyOutBeforeMoneyInOnTheSameDay() {
        List<ForecastItem> items = List.of(
                ForecastItem.of(date(1, 15), "Pay", new BigDecimal("500.00"), null, false),
                ForecastItem.of(date(1, 15), "Rent", new BigDecimal("-300.00"), ExpenseCategory.RENT, false));

        Projection projection = projector.project(new BigDecimal("100.00"), items, FROM, TO);

        assertThat(projection.items().get(0).description()).isEqualTo("Rent");
        assertThat(projection.lowestBalance()).isEqualByComparingTo("-200.00");
        assertThat(projection.runsOutOn()).isEqualTo(date(1, 15));
        assertThat(projection.endingBalance()).isEqualByComparingTo("300.00");
    }

    @Test
    void balanceThatNeverDropsHasNoLowPointAndNoShortfall() {
        Projection projection = projector.project(new BigDecimal("500.00"),
                List.of(ForecastItem.of(date(2, 1), "GIC", new BigDecimal("2100.00"), null, false)), FROM, TO);

        assertThat(projection.lowestBalance()).isEqualByComparingTo("500.00");
        assertThat(projection.lowestBalanceDate()).isNull();
        assertThat(projection.runsOutOn()).isNull();
        assertThat(projection.shortfall(BigDecimal.ZERO)).isEqualByComparingTo("0");
    }

    @Test
    void theOnlyDifferenceBetweenBaselineAndWhatIfIsTheChange() {
        List<ForecastItem> base = baseline(List.of(), List.of(expense("Rent", "850.00", ExpenseFrequency.MONTHLY, date(1, 1))), List.of());
        List<ForecastItem> withFee = new ArrayList<>(base);
        withFee.addAll(projector.changeItems(
                List.of(change(ChangeType.ONE_OFF_COST, "Fee increase", "1200.00", date(1, 5), null)), FROM, TO));

        Projection baseline = projector.project(new BigDecimal("5000.00"), base, FROM, TO);
        Projection whatIf = projector.project(new BigDecimal("5000.00"), withFee, FROM, TO);

        assertThat(baseline.endingBalance()).isEqualByComparingTo("1600.00");
        assertThat(whatIf.endingBalance()).isEqualByComparingTo("400.00");
        assertThat(baseline.runsOutOn()).isNull();
        assertThat(whatIf.runsOutOn()).isNull();
    }

    // --- Helpers ---

    private List<ForecastItem> baseline(List<FundingSource> funding, List<RecurringExpense> expenses, List<UpcomingPayment> payments) {
        return projector.baselineItems(funding, expenses, payments, FROM, TO, notes);
    }

    private static LocalDate date(int month, int day) {
        return LocalDate.of(2027, month, day);
    }

    private static RecurringExpense expense(String name, String amount, ExpenseFrequency frequency, LocalDate nextDue) {
        RecurringExpense expense = new RecurringExpense(null);
        expense.setExpenseName(name);
        expense.setCategory(name.equals("Rent") ? ExpenseCategory.RENT : ExpenseCategory.OTHER);
        expense.setAmount(new BigDecimal(amount));
        expense.setFrequency(frequency);
        expense.setNextDueDate(nextDue);
        expense.setExpenseType(ExpenseType.FIXED);
        expense.setCurrency("CAD");
        return expense;
    }

    private static FundingSource funding(FundingSourceType type, String description, String amount, LocalDate next,
                                         boolean recurring, FundingFrequency frequency) {
        FundingSource source = new FundingSource(null);
        source.setSourceType(type);
        source.setDescription(description);
        source.setEstimatedAmount(amount == null ? null : new BigDecimal(amount));
        source.setNextExpectedDate(next);
        source.setRecurring(recurring);
        source.setFrequency(frequency);
        source.setCurrency("CAD");
        return source;
    }

    private static UpcomingPayment payment(String name, String amount, LocalDate due, boolean paid) {
        UpcomingPayment payment = new UpcomingPayment(null);
        payment.setPaymentName(name);
        payment.setAmount(new BigDecimal(amount));
        payment.setDueDate(due);
        payment.setPaid(paid);
        payment.setCurrency("CAD");
        return payment;
    }

    private static ScenarioChange change(ChangeType type, String description, String amount, LocalDate start, LocalDate end) {
        return new ScenarioChange(type, description, new BigDecimal(amount), start, end, null);
    }
}
