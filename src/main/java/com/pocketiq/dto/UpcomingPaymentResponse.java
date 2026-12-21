package com.pocketiq.dto;

import com.pocketiq.entity.UpcomingPayment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record UpcomingPaymentResponse(
        Long id,
        String paymentName,
        BigDecimal amount,
        LocalDate dueDate,
        String currency,
        Boolean isPaid,
        String notes,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static UpcomingPaymentResponse from(UpcomingPayment payment) {
        return new UpcomingPaymentResponse(
                payment.getId(),
                payment.getPaymentName(),
                payment.getAmount(),
                payment.getDueDate(),
                payment.getCurrency(),
                payment.isPaid(),
                payment.getNotes(),
                payment.getCreatedAt(),
                payment.getUpdatedAt()
        );
    }
}
