package com.pocketiq.dto;

import com.pocketiq.enums.ChangeType;
import com.pocketiq.enums.ExpenseCategory;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One change in a what-if scenario. The amount is in CAD and is always positive for ONE_OFF_COST and
 * FUNDS_RELEASED; for the recurring types a negative amount means the cost or income goes down.
 * Running a scenario never changes the student's saved data.
 */
public record ScenarioChange(
        @NotNull(message = "Change type is required")
        ChangeType type,

        @NotBlank(message = "Description is required")
        @Size(max = 100, message = "Description must be 100 characters or fewer")
        String description,

        @NotNull(message = "Amount is required")
        @Digits(integer = 10, fraction = 2, message = "Amount must have at most 2 decimal places")
        BigDecimal amount,

        @NotNull(message = "Start date is required")
        LocalDate startDate,

        /** Recurring changes only. Null means the change lasts until the end of the projection. */
        LocalDate endDate,

        /** Optional, so that re-budgeting can see which category a recurring change belongs to. */
        ExpenseCategory category
) {
}
