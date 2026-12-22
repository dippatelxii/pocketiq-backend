package com.pocketiq.dto;

import com.pocketiq.enums.BillConfidence;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * A bill found by its repeating pattern in the student's statements.
 * amount is the latest charge for a steady (FIXED) bill and the average for one that varies
 * (VARIABLE). monthlyAmount is the same bill spread over an average month.
 * alreadyTrackedAs names the expense the student typed in during onboarding that this bill
 * matches; it is null for a bill the student has not recorded, which is the one worth adding.
 */
public record DetectedBill(
        String name,
        ExpenseCategory category,
        ExpenseFrequency frequency,
        ExpenseType expenseType,
        BigDecimal amount,
        BigDecimal monthlyAmount,
        int occurrences,
        LocalDate lastSeen,
        LocalDate nextExpected,
        BillConfidence confidence,
        String alreadyTrackedAs
) {
    public DetectedBill trackedAs(String expenseName) {
        return new DetectedBill(name, category, frequency, expenseType, amount, monthlyAmount, occurrences,
                lastSeen, nextExpected, confidence, expenseName);
    }
}
