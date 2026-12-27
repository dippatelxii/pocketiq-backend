package com.pocketiq.dto;

import com.pocketiq.enums.AccountType;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record BankAccountRequest(

        @NotBlank(message = "Account name is required")
        @Size(max = 100, message = "Account name must be at most 100 characters")
        String accountName,

        @NotBlank(message = "Institution name is required")
        @Size(max = 100, message = "Institution name must be at most 100 characters")
        String institutionName,

        @NotNull(message = "Account type is required")
        AccountType accountType,

        @NotNull(message = "Current balance is required")
        @PositiveOrZero(message = "Current balance cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Current balance must have at most 10 digits and 2 decimal places")
        BigDecimal currentBalance,

        @Pattern(regexp = "[A-Z]{3}", message = "Currency must be a 3-letter code such as CAD")
        String currency
) {

    public BankAccountRequest {
        currency = currency == null ? "CAD" : currency;
    }
}
