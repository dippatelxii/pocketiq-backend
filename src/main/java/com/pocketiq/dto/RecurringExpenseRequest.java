package com.pocketiq.dto;

import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record RecurringExpenseRequest(

        @NotBlank(message = "Expense name is required")
        @Size(max = 100, message = "Expense name must be at most 100 characters")
        String expenseName,

        @NotNull(message = "Category is required")
        ExpenseCategory category,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Amount must have at most 10 digits and 2 decimal places")
        BigDecimal amount,

        @NotNull(message = "Frequency is required")
        ExpenseFrequency frequency,

        LocalDate nextDueDate,

        @NotNull(message = "Expense type is required")
        ExpenseType expenseType,

        @Pattern(regexp = "[A-Z]{3}", message = "Currency must be a 3-letter code such as CAD")
        String currency
) {

    public RecurringExpenseRequest {
        currency = currency == null ? "CAD" : currency;
    }
}
