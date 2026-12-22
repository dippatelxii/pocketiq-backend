package com.pocketiq.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** One of the scenarios in a comparison, such as "Move to a cheaper room" or "Work more hours". */
public record NamedScenario(
        @NotBlank(message = "Scenario name is required")
        @Size(max = 60, message = "Scenario name must be 60 characters or fewer")
        String name,

        @NotEmpty(message = "Add at least one change")
        @Size(max = 20, message = "A scenario can have at most 20 changes")
        List<@Valid ScenarioChange> changes
) {
}
