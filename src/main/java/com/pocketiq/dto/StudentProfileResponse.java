package com.pocketiq.dto;

import com.pocketiq.entity.StudentProfile;
import com.pocketiq.enums.Province;
import com.pocketiq.enums.ReviewFrequency;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record StudentProfileResponse(
        Long id,
        String institutionName,
        Province province,
        String programName,
        LocalDate programStartDate,
        LocalDate expectedGraduationDate,
        Boolean internationalStudent,
        String primaryFinancialGoal,
        ReviewFrequency reviewFrequency,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static StudentProfileResponse from(StudentProfile profile) {
        return new StudentProfileResponse(
                profile.getId(),
                profile.getInstitutionName(),
                profile.getProvince(),
                profile.getProgramName(),
                profile.getProgramStartDate(),
                profile.getExpectedGraduationDate(),
                profile.getInternationalStudent(),
                profile.getPrimaryFinancialGoal(),
                profile.getReviewFrequency(),
                profile.getCreatedAt(),
                profile.getUpdatedAt()
        );
    }
}
