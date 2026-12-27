package com.pocketiq.service;

import com.pocketiq.dto.StudentProfileRequest;
import com.pocketiq.dto.StudentProfileResponse;
import com.pocketiq.entity.StudentProfile;
import com.pocketiq.entity.User;
import com.pocketiq.exception.InvalidRequestException;
import com.pocketiq.exception.ResourceNotFoundException;
import com.pocketiq.repository.StudentProfileRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentProfileService {

    private final StudentProfileRepository studentProfileRepository;
    private final CurrentUserService currentUserService;

    public StudentProfileService(
            StudentProfileRepository studentProfileRepository,
            CurrentUserService currentUserService) {

        this.studentProfileRepository = studentProfileRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public StudentProfileResponse getProfile() {
        return StudentProfileResponse.from(requireCurrentProfile());
    }

    @Transactional
    public StudentProfileResponse saveProfile(StudentProfileRequest request) {

        if (request.programStartDate() != null
                && request.expectedGraduationDate() != null
                && request.expectedGraduationDate().isBefore(request.programStartDate())) {
            throw new InvalidRequestException("expectedGraduationDate",
                    "Expected graduation date cannot be before the program start date");
        }

        User user = currentUserService.getCurrentUser();
        StudentProfile profile = studentProfileRepository.findByUserId(user.getId())
                .orElseGet(() -> new StudentProfile(user));

        profile.setInstitutionName(request.institutionName().trim());
        profile.setProvince(request.province());
        profile.setProgramName(request.programName().trim());
        profile.setProgramStartDate(request.programStartDate());
        profile.setExpectedGraduationDate(request.expectedGraduationDate());
        profile.setInternationalStudent(request.internationalStudent());
        profile.setPrimaryFinancialGoal(request.primaryFinancialGoal());
        profile.setReviewFrequency(request.reviewFrequency());

        // Flushed so that the response carries the new updatedAt
        return StudentProfileResponse.from(studentProfileRepository.saveAndFlush(profile));
    }

    /** The other onboarding records belong to the profile, so it has to be saved before them. */
    StudentProfile requireCurrentProfile() {
        return studentProfileRepository.findByUserId(currentUserService.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Student profile not found. Please save your profile first"));
    }
}
