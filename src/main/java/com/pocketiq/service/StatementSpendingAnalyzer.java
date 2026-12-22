package com.pocketiq.service;

import com.pocketiq.dto.CategoryAverage;
import com.pocketiq.dto.StatementSpendingSummary;
import com.pocketiq.dto.StatementTransaction;
import com.pocketiq.enums.ExpenseCategory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Turns cleaned statement transactions into an average month. The number of months is the days
 * the statements cover divided by 30.44 (an average month), so two months of statements give
 * half their totals. Less than a month counts as one month, so a short statement is not inflated.
 */
@Component
public class StatementSpendingAnalyzer {

    private static final BigDecimal DAYS_PER_MONTH = new BigDecimal("30.44");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal NONE = BigDecimal.ZERO.setScale(2);

    private final SpendingCategorizer categorizer;

    public StatementSpendingAnalyzer(SpendingCategorizer categorizer) {
        this.categorizer = categorizer;
    }

    public StatementSpendingSummary summarize(TransactionCleaner.Cleaned cleaned) {
        List<String> notes = new ArrayList<>();
        List<StatementTransaction> all = new ArrayList<>(cleaned.kept());
        all.addAll(cleaned.transfers());
        if (all.isEmpty()) {
            notes.add("No bank statements are uploaded yet");
            return new StatementSpendingSummary(null, null, 0, NONE, NONE, List.of(), 0, cleaned.duplicatesRemoved(), notes);
        }

        LocalDate from = all.stream().map(StatementTransaction::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = all.stream().map(StatementTransaction::date).max(Comparator.naturalOrder()).orElseThrow();
        int days = (int) ChronoUnit.DAYS.between(from, to) + 1;
        BigDecimal months = BigDecimal.valueOf(days).divide(DAYS_PER_MONTH, 10, RoundingMode.HALF_UP).max(BigDecimal.ONE);

        BigDecimal income = BigDecimal.ZERO;
        BigDecimal spending = BigDecimal.ZERO;
        Map<ExpenseCategory, BigDecimal> totals = new EnumMap<>(ExpenseCategory.class);
        Map<ExpenseCategory, Integer> counts = new EnumMap<>(ExpenseCategory.class);
        for (StatementTransaction tx : cleaned.kept()) {
            if (tx.isWithdrawal()) {
                BigDecimal spent = tx.amount().negate();
                ExpenseCategory category = categorizer.categorize(tx.description());
                spending = spending.add(spent);
                totals.merge(category, spent, BigDecimal::add);
                counts.merge(category, 1, Integer::sum);
            } else {
                income = income.add(tx.amount());
            }
        }

        List<CategoryAverage> categories = new ArrayList<>();
        for (Map.Entry<ExpenseCategory, BigDecimal> total : totals.entrySet()) {
            categories.add(new CategoryAverage(
                    total.getKey(),
                    total.getValue().divide(months, 2, RoundingMode.HALF_UP),
                    total.getValue().setScale(2, RoundingMode.HALF_UP),
                    counts.get(total.getKey()),
                    total.getValue().multiply(HUNDRED).divide(spending, 1, RoundingMode.HALF_UP)));
        }
        categories.sort(Comparator.comparing(CategoryAverage::totalSpent).reversed());

        notes.add("Based on " + days + " days of statements, from " + from + " to " + to);
        if (days < 28) {
            notes.add("Less than a month of statements is uploaded, so the totals are counted as one month");
        }
        if (!cleaned.transfers().isEmpty()) {
            notes.add(count(cleaned.transfers().size(), "transfer between your own accounts was", "transfers between your own accounts were")
                    + " left out");
        }
        if (cleaned.duplicatesRemoved() > 0) {
            notes.add(count(cleaned.duplicatesRemoved(), "transaction appeared in more than one statement and was",
                    "transactions appeared in more than one statement and were") + " counted once");
        }

        return new StatementSpendingSummary(from, to, days,
                income.divide(months, 2, RoundingMode.HALF_UP),
                spending.divide(months, 2, RoundingMode.HALF_UP),
                List.copyOf(categories), cleaned.transfers().size(), cleaned.duplicatesRemoved(), List.copyOf(notes));
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
