package com.pocketiq.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/**
 * A what-if scenario to run against the student's saved accounts, funding, expenses and payments.
 * projectUntil defaults to six months from today when it is left out.
 */
public record ScenarioRequest(
        @NotEmpty(message = "Add at least one change")
        @Size(max = 20, message = "A scenario can have at most 20 changes")
        List<@Valid ScenarioChange> changes,

        LocalDate projectUntil
) {
}
