package com.pocketiq.service;

import com.pocketiq.dto.StatementTransaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

/** Builds statement transactions for tests. Amounts are signed: negative is money out. */
final class StatementTestData {

    private static final AtomicLong IDS = new AtomicLong();

    private StatementTestData() {
    }

    static StatementTransaction tx(long statementId, LocalDate date, String description, String amount) {
        return new StatementTransaction(IDS.incrementAndGet(), statementId, date, description, new BigDecimal(amount));
    }

    static LocalDate date(int month, int day) {
        return LocalDate.of(2027, month, day);
    }
}
