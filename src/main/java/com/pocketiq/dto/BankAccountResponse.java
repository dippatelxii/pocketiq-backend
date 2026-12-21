package com.pocketiq.dto;

import com.pocketiq.entity.BankAccount;
import com.pocketiq.enums.AccountType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BankAccountResponse(
        Long id,
        String accountName,
        String institutionName,
        AccountType accountType,
        BigDecimal currentBalance,
        String currency,
        LocalDateTime balanceUpdatedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static BankAccountResponse from(BankAccount account) {
        return new BankAccountResponse(
                account.getId(),
                account.getAccountName(),
                account.getInstitutionName(),
                account.getAccountType(),
                account.getCurrentBalance(),
                account.getCurrency(),
                account.getBalanceUpdatedAt(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
