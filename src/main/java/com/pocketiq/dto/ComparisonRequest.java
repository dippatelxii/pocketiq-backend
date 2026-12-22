package com.pocketiq.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** Two to five scenarios to run against the same saved data. projectUntil defaults to six months from today. */
public record ComparisonRequest(
        @NotNull(message = "Add at least two scenarios")
        @Size(min = 2, max = 5, message = "Compare between 2 and 5 scenarios")
        List<@Valid NamedScenario> scenarios,

        LocalDate projectUntil
) {
}
