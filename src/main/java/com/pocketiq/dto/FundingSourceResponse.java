package com.pocketiq.dto;

import com.pocketiq.entity.FundingSource;
import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record FundingSourceResponse(
        Long id,
        FundingSourceType sourceType,
        String description,
        BigDecimal estimatedAmount,
        String currency,
        FundingFrequency frequency,
        LocalDate nextExpectedDate,
        Boolean isRecurring,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static FundingSourceResponse from(FundingSource source) {
        return new FundingSourceResponse(
                source.getId(),
                source.getSourceType(),
                source.getDescription(),
                source.getEstimatedAmount(),
                source.getCurrency(),
                source.getFrequency(),
                source.getNextExpectedDate(),
                source.isRecurring(),
                source.getNotes(),
                source.getCreatedAt(),
                source.getUpdatedAt()
        );
    }
}
