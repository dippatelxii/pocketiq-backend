package com.pocketiq.dto;

import com.pocketiq.enums.Province;
import com.pocketiq.enums.ReviewFrequency;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** The dates may be left out while saving progress, but are needed to complete onboarding. */
public record StudentProfileRequest(

        @NotBlank(message = "Institution name is required")
        @Size(max = 150, message = "Institution name must be at most 150 characters")
        String institutionName,

        @NotNull(message = "Province is required")
        Province province,

        @NotBlank(message = "Program name is required")
        @Size(max = 150, message = "Program name must be at most 150 characters")
        String programName,

        LocalDate programStartDate,

        LocalDate expectedGraduationDate,

        Boolean internationalStudent,

        @Size(max = 255, message = "Primary financial goal must be at most 255 characters")
        String primaryFinancialGoal,

        ReviewFrequency reviewFrequency
) {
}
