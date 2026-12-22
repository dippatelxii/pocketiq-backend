package com.pocketiq.service;

import com.pocketiq.dto.CategoryAverage;
import com.pocketiq.dto.StatementSpendingSummary;
import com.pocketiq.enums.ExpenseCategory;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.pocketiq.service.StatementTestData.date;
import static com.pocketiq.service.StatementTestData.tx;
import static org.assertj.core.api.Assertions.assertThat;

class StatementSpendingAnalyzerTest {

    private final StatementSpendingAnalyzer analyzer = new StatementSpendingAnalyzer(new SpendingCategorizer());

    @Test
    void averagesLessThanAMonthAsOneMonth() {
        StatementSpendingSummary summary = analyzer.summarize(new TransactionCleaner.Cleaned(
                List.of(
                        tx(1, date(1, 1), "PAYROLL", "1000.00"),
                        tx(1, date(1, 3), "NO FRILLS", "-60.00"),
                        tx(1, date(1, 10), "NO FRILLS", "-40.00"),
                        tx(1, date(1, 15), "NETFLIX.COM", "-16.99")),
                List.of(tx(1, date(1, 20), "TRANSFER TO SAVINGS", "-200.00")),
                0));

        assertThat(summary.daysCovered()).isEqualTo(20);
        assertThat(summary.monthlyIncome()).isEqualByComparingTo("1000.00");
        assertThat(summary.monthlySpending()).isEqualByComparingTo("116.99");
        assertThat(summary.categories()).extracting(CategoryAverage::category)
                .containsExactly(ExpenseCategory.GROCERIES, ExpenseCategory.SUBSCRIPTIONS);

        CategoryAverage groceries = summary.categories().get(0);
        assertThat(groceries.totalSpent()).isEqualByComparingTo("100.00");
        assertThat(groceries.monthlyAverage()).isEqualByComparingTo("100.00");
        assertThat(groceries.transactionCount()).isEqualTo(2);
        assertThat(groceries.sharePercent()).isEqualByComparingTo("85.5");

        assertThat(summary.transfersExcluded()).isEqualTo(1);
        assertThat(summary.notes()).containsExactly(
                "Based on 20 days of statements, from 2027-01-01 to 2027-01-20",
                "Less than a month of statements is uploaded, so the totals are counted as one month",
                "1 transfer between your own accounts was left out");
    }

    @Test
    void spreadsLongerStatementsOverAverageMonths() {
        // January 1 to March 2 is 61 days, or 2.004 average months of 30.44 days
        StatementSpendingSummary summary = analyzer.summarize(new TransactionCleaner.Cleaned(
                List.of(
                        tx(1, date(1, 1), "LANDLORD RENT", "-1500.00"),
                        tx(1, date(2, 1), "LANDLORD RENT", "-1500.00"),
                        tx(1, date(3, 2), "NO FRILLS", "-400.00")),
                List.of(),
                2));

        assertThat(summary.daysCovered()).isEqualTo(61);
        assertThat(summary.categories().get(0).category()).isEqualTo(ExpenseCategory.RENT);
        assertThat(summary.categories().get(0).monthlyAverage()).isEqualByComparingTo("1497.05");
        assertThat(summary.categories().get(1).monthlyAverage()).isEqualByComparingTo("199.61");
        assertThat(summary.notes()).contains("2 transactions appeared in more than one statement and were counted once");
    }

    @Test
    void explainsWhenNoStatementsAreUploaded() {
        StatementSpendingSummary summary = analyzer.summarize(new TransactionCleaner.Cleaned(List.of(), List.of(), 0));

        assertThat(summary.from()).isNull();
        assertThat(summary.monthlySpending()).isEqualByComparingTo("0.00");
        assertThat(summary.categories()).isEmpty();
        assertThat(summary.notes()).containsExactly("No bank statements are uploaded yet");
    }
}
