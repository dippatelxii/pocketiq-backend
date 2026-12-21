package com.pocketiq.dto;

import com.pocketiq.enums.ExpenseCategory;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One expected movement of money in a projection. amount is signed: negative is money out.
 * balanceAfter is the combined balance once this item is applied, and is null until projected.
 */
public record ForecastItem(
        LocalDate date,
        String description,
        BigDecimal amount,
        ExpenseCategory category,
        boolean fromScenario,
        BigDecimal balanceAfter
) {

    public static ForecastItem of(LocalDate date, String description, BigDecimal amount,
                                  ExpenseCategory category, boolean fromScenario) {
        return new ForecastItem(date, description, amount, category, fromScenario, null);
    }

    public ForecastItem withBalanceAfter(BigDecimal balance) {
        return new ForecastItem(date, description, amount, category, fromScenario, balance);
    }
}
