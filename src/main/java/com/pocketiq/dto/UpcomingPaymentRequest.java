package com.pocketiq.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

public record UpcomingPaymentRequest(

        @NotBlank(message = "Payment name is required")
        @Size(max = 100, message = "Payment name must be at most 100 characters")
        String paymentName,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "Amount must have at most 10 digits and 2 decimal places")
        BigDecimal amount,

        @NotNull(message = "Due date is required")
        LocalDate dueDate,

        @Pattern(regexp = "[A-Z]{3}", message = "Currency must be a 3-letter code such as CAD")
        String currency,

        Boolean isPaid,

        @Size(max = 1000, message = "Notes must be at most 1000 characters")
        String notes
) {

    public UpcomingPaymentRequest {
        currency = currency == null ? "CAD" : currency;
        isPaid = isPaid != null && isPaid;
    }
}
