package com.pocketiq.dto;

import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record FundingSourceRequest(

        @NotNull(message = "Source type is required")
        FundingSourceType sourceType,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description,

        @Positive(message = "Estimated amount must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Estimated amount must have at most 10 digits and 2 decimal places")
        BigDecimal estimatedAmount,

        @Pattern(regexp = "[A-Z]{3}", message = "Currency must be a 3-letter code such as CAD")
        String currency,

        FundingFrequency frequency,

        LocalDate nextExpectedDate,

        Boolean isRecurring,

        @Size(max = 1000, message = "Notes must be at most 1000 characters")
        String notes
) {

    public FundingSourceRequest {
        currency = currency == null ? "CAD" : currency;
        isRecurring = isRecurring != null && isRecurring;
    }
}
