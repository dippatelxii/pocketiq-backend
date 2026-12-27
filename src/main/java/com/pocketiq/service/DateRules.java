package com.pocketiq.service;

import com.pocketiq.exception.InvalidRequestException;

import java.time.LocalDate;
import java.time.ZoneId;

final class DateRules {

    // The server may run in UTC, which is already tomorrow during a Canadian evening.
    // Using the westernmost zone means no student has "today" rejected as a past date.
    private static final ZoneId WESTERNMOST_ZONE = ZoneId.of("America/Vancouver");

    private DateRules() {
    }

    /**
     * Rejects a past date unless it is the one already saved. Without that exception (which is why
     * this is not @FutureOrPresent) a payment could not be marked as paid after its due date.
     */
    static void requireNotPast(String field, LocalDate date, LocalDate savedDate) {
        if (date != null && !date.equals(savedDate) && date.isBefore(LocalDate.now(WESTERNMOST_ZONE))) {
            throw new InvalidRequestException(field, "Date cannot be in the past");
        }
    }
}
