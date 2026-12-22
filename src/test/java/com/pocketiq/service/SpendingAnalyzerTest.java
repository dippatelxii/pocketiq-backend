package com.pocketiq.service;

import com.pocketiq.dto.CategorySpending;
import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SpendingAnalyzerTest {

    private final SpendingAnalyzer analyzer = new SpendingAnalyzer();

    @Test
    void convertsEveryFrequencyToAnAverageMonth() {
        assertThat(monthlyOf("100.00", ExpenseFrequency.WEEKLY)).isEqualByComparingTo("433.33");
        assertThat(monthlyOf("100.00", ExpenseFrequency.BIWEEKLY)).isEqualByComparingTo("216.67");
        assertThat(monthlyOf("100.00", ExpenseFrequency.MONTHLY)).isEqualByComparingTo("100.00");
        assertThat(monthlyOf("1200.00", ExpenseFrequency.YEARLY)).isEqualByComparingTo("100.00");
    }

    @Test
    void roundsOnceAtTheEndInsteadOfPerExpense() {
        // Three weekly $10 expenses: 3 x 43.333... = 130.00, not 3 x 43.33 = 129.99
        SpendingSummary summary = analyzer.summarize(List.of(
                expense(ExpenseCategory.GROCERIES, "10.00", ExpenseFrequency.WEEKLY, ExpenseType.VARIABLE),
                expense(ExpenseCategory.GROCERIES, "10.00", ExpenseFrequency.WEEKLY, ExpenseType.VARIABLE),
                expense(ExpenseCategory.GROCERIES, "10.00", ExpenseFrequency.WEEKLY, ExpenseType.VARIABLE)));

        assertThat(summary.totalMonthly()).isEqualByComparingTo("130.00");
    }

    @Test
    void groupsByCategoryFromMostToLeastExpensive() {
        SpendingSummary summary = analyzer.summarize(List.of(
                expense(ExpenseCategory.PHONE, "50.00", ExpenseFrequency.MONTHLY, ExpenseType.FIXED),
                expense(ExpenseCategory.RENT, "850.00", ExpenseFrequency.MONTHLY, ExpenseType.FIXED),
                expense(ExpenseCategory.GROCERIES, "60.00", ExpenseFrequency.WEEKLY, ExpenseType.VARIABLE),
                expense(ExpenseCategory.GROCERIES, "40.00", ExpenseFrequency.MONTHLY, ExpenseType.FIXED)));

        assertThat(summary.categories()).extracting(CategorySpending::category)
                .containsExactly(ExpenseCategory.RENT, ExpenseCategory.GROCERIES, ExpenseCategory.PHONE);
        assertThat(summary.totalMonthly()).isEqualByComparingTo("1200.00");
        assertThat(summary.fixedMonthly()).isEqualByComparingTo("940.00");
        assertThat(summary.variableMonthly()).isEqualByComparingTo("260.00");

        CategorySpending groceries = summary.categories().get(1);
        assertThat(groceries.monthlyAmount()).isEqualByComparingTo("300.00");
        assertThat(groceries.fixedAmount()).isEqualByComparingTo("40.00");
        assertThat(groceries.variableAmount()).isEqualByComparingTo("260.00");
        assertThat(groceries.sharePercent()).isEqualByComparingTo("25.0");
        assertThat(summary.notes()).isEmpty();
    }

    @Test
    void leavesOutOtherCurrenciesAndExplains() {
        RecurringExpense usd = expense(ExpenseCategory.SUBSCRIPTIONS, "20.00", ExpenseFrequency.MONTHLY, ExpenseType.FIXED);
        usd.setCurrency("USD");

        SpendingSummary summary = analyzer.summarize(List.of(usd));

        assertThat(summary.categories()).isEmpty();
        assertThat(summary.totalMonthly()).isEqualByComparingTo("0.00");
        assertThat(summary.notes()).containsExactly("Subscriptions was left out because it is not in CAD");
    }

    private BigDecimal monthlyOf(String amount, ExpenseFrequency frequency) {
        return analyzer.summarize(List.of(expense(ExpenseCategory.OTHER, amount, frequency, ExpenseType.FIXED))).totalMonthly();
    }

    static RecurringExpense expense(ExpenseCategory category, String amount, ExpenseFrequency frequency, ExpenseType type) {
        RecurringExpense expense = new RecurringExpense(null);
        String name = category.name().charAt(0) + category.name().substring(1).toLowerCase();
        expense.setExpenseName(name);
        expense.setCategory(category);
        expense.setAmount(new BigDecimal(amount));
        expense.setFrequency(frequency);
        expense.setExpenseType(type);
        expense.setCurrency("CAD");
        return expense;
    }
}
