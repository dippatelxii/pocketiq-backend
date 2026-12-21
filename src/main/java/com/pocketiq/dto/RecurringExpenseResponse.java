package com.pocketiq.dto;

import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record RecurringExpenseResponse(
        Long id,
        String expenseName,
        ExpenseCategory category,
        BigDecimal amount,
        ExpenseFrequency frequency,
        LocalDate nextDueDate,
        ExpenseType expenseType,
        String currency,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static RecurringExpenseResponse from(RecurringExpense expense) {
        return new RecurringExpenseResponse(
                expense.getId(),
                expense.getExpenseName(),
                expense.getCategory(),
                expense.getAmount(),
                expense.getFrequency(),
                expense.getNextDueDate(),
                expense.getExpenseType(),
                expense.getCurrency(),
                expense.getCreatedAt(),
                expense.getUpdatedAt()
        );
    }
}
