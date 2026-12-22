package com.pocketiq.service;

import com.pocketiq.dto.CategorySpending;
import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Turns expenses into an average month per category. It has no database access, so the same
 * logic can later run on spending found in imported bank statements.
 *
 * Amounts are kept unrounded while adding up and rounded to cents once at the end, so a weekly
 * expense of $100 counts as $433.33 a month rather than drifting by a cent per expense.
 */
@Component
public class SpendingAnalyzer {

    private static final int WORKING_SCALE = 10;
    private static final BigDecimal TWELVE = BigDecimal.valueOf(12);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public SpendingSummary summarize(List<RecurringExpense> expenses) {
        List<String> notes = new ArrayList<>();
        Map<ExpenseCategory, BigDecimal> fixed = new EnumMap<>(ExpenseCategory.class);
        Map<ExpenseCategory, BigDecimal> variable = new EnumMap<>(ExpenseCategory.class);

        for (RecurringExpense expense : expenses) {
            if (!CashFlowProjector.CAD.equals(expense.getCurrency())) {
                notes.add(expense.getExpenseName() + " was left out because it is not in CAD");
                continue;
            }
            Map<ExpenseCategory, BigDecimal> bucket = expense.getExpenseType() == ExpenseType.VARIABLE ? variable : fixed;
            bucket.merge(expense.getCategory(), monthly(expense.getAmount(), expense.getFrequency()), BigDecimal::add);
        }

        BigDecimal total = sum(fixed).add(sum(variable));
        List<CategorySpending> categories = new ArrayList<>();
        for (ExpenseCategory category : ExpenseCategory.values()) {
            BigDecimal fixedAmount = fixed.getOrDefault(category, BigDecimal.ZERO);
            BigDecimal variableAmount = variable.getOrDefault(category, BigDecimal.ZERO);
            BigDecimal monthly = fixedAmount.add(variableAmount);
            if (monthly.signum() == 0) {
                continue;
            }
            categories.add(new CategorySpending(
                    category,
                    cents(monthly),
                    cents(fixedAmount),
                    cents(variableAmount),
                    monthly.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP)));
        }
        categories.sort(Comparator.comparing(CategorySpending::monthlyAmount).reversed());

        return new SpendingSummary(cents(total), cents(sum(fixed)), cents(sum(variable)), List.copyOf(categories), List.copyOf(notes));
    }

    /** The amount in an average month, unrounded: 52 weeks or 26 fortnights spread over 12 months. */
    static BigDecimal monthly(BigDecimal amount, ExpenseFrequency frequency) {
        return switch (frequency) {
            case WEEKLY -> amount.multiply(BigDecimal.valueOf(52)).divide(TWELVE, WORKING_SCALE, RoundingMode.HALF_UP);
            case BIWEEKLY -> amount.multiply(BigDecimal.valueOf(26)).divide(TWELVE, WORKING_SCALE, RoundingMode.HALF_UP);
            case MONTHLY -> amount;
            case YEARLY -> amount.divide(TWELVE, WORKING_SCALE, RoundingMode.HALF_UP);
        };
    }

    private static BigDecimal sum(Map<ExpenseCategory, BigDecimal> amounts) {
        return amounts.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP);
    }
}
