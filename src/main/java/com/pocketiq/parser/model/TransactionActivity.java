package com.pocketiq.parser.model;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TransactionActivity(
        LocalDate date,
        String description,
        BigDecimal withdrawals,
        BigDecimal deposits,
        BigDecimal balance
) {
    @Override
    public String toString() {
        return "TransactionActivity[REDACTED]";
    }
}