package com.pocketiq.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/** Inputs for a hypothetical event. No financial records are modified. */
public record ScenarioSimulationRequest(
        @NotBlank @Size(max = 100) String title,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotNull LocalDate dueDate,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @DecimalMin("0.00") BigDecimal protectedReserve,
        Set<Long> excludedAccountIds,
        Map<String, @DecimalMin("0.00") BigDecimal> categoryMonthlyTargets
) {
    public ScenarioSimulationRequest {
        currency = currency == null ? "CAD" : currency.trim().toUpperCase();
        protectedReserve = protectedReserve == null ? BigDecimal.ZERO : protectedReserve;
        excludedAccountIds = excludedAccountIds == null ? Set.of() : Set.copyOf(excludedAccountIds);
        categoryMonthlyTargets = categoryMonthlyTargets == null ? Map.of() : Map.copyOf(categoryMonthlyTargets);
    }
}
