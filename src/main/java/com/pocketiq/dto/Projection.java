package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The student's combined balance from one day to another, item by item.
 * runsOutOn is the first day the balance goes below zero, or null if it never does.
 * lowestBalanceDate is null when the balance never drops below the starting balance.
 */
public record Projection(
        LocalDate from,
        LocalDate to,
        BigDecimal startingBalance,
        BigDecimal endingBalance,
        BigDecimal lowestBalance,
        LocalDate lowestBalanceDate,
        LocalDate runsOutOn,
        List<ForecastItem> items
) {

    /** How much more money is needed to keep the balance at or above the buffer the whole time. */
    public BigDecimal shortfall(BigDecimal buffer) {
        BigDecimal gap = buffer.subtract(lowestBalance);
        return gap.signum() > 0 ? gap : BigDecimal.ZERO.setScale(2);
    }
}
