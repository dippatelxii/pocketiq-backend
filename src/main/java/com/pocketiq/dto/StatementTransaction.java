package com.pocketiq.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One row from an uploaded bank statement, as the statement analysis reads it.
 * amount is signed: negative is money out (a withdrawal), positive is money in (a deposit).
 * statementId tells apart statements, and so accounts, which transfer detection relies on.
 */
public record StatementTransaction(
        Long id,
        Long statementId,
        LocalDate date,
        String description,
        BigDecimal amount
) {
    public boolean isWithdrawal() {
        return amount.signum() < 0;
    }
}
