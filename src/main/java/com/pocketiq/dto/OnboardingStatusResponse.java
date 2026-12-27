package com.pocketiq.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** missingRequirements maps what is still needed to a message for the student; empty when nothing is. */
public record OnboardingStatusResponse(
        boolean onboardingCompleted,
        LocalDateTime onboardingCompletedAt,
        Map<String, String> missingRequirements
) {
}
