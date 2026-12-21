package com.pocketiq.service;

import com.pocketiq.dto.BankAccountResponse;
import com.pocketiq.dto.FundingSourceResponse;
import com.pocketiq.dto.OnboardingResponse;
import com.pocketiq.dto.OnboardingStatusResponse;
import com.pocketiq.dto.StudentProfileResponse;
import com.pocketiq.entity.StudentProfile;
import com.pocketiq.exception.InvalidRequestException;
import com.pocketiq.repository.StudentProfileRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OnboardingService {

    private final StudentProfileRepository studentProfileRepository;
    private final CurrentUserService currentUserService;
    private final FundingSourceService fundingSourceService;
    private final BankAccountService bankAccountService;
    private final RecurringExpenseService recurringExpenseService;
    private final UpcomingPaymentService upcomingPaymentService;

    public OnboardingService(
            StudentProfileRepository studentProfileRepository,
            CurrentUserService currentUserService,
            FundingSourceService fundingSourceService,
            BankAccountService bankAccountService,
            RecurringExpenseService recurringExpenseService,
            UpcomingPaymentService upcomingPaymentService) {

        this.studentProfileRepository = studentProfileRepository;
        this.currentUserService = currentUserService;
        this.fundingSourceService = fundingSourceService;
        this.bankAccountService = bankAccountService;
        this.recurringExpenseService = recurringExpenseService;
        this.upcomingPaymentService = upcomingPaymentService;
    }

    @Transactional(readOnly = true)
    public OnboardingResponse getOverview() {

        StudentProfile profile = findProfile();
        List<FundingSourceResponse> fundingSources = fundingSourceService.getAll();
        List<BankAccountResponse> bankAccounts = bankAccountService.getAll();

        return new OnboardingResponse(
                toStatus(profile, findMissingRequirements(profile, fundingSources, bankAccounts)),
                profile == null ? null : StudentProfileResponse.from(profile),
                fundingSources,
                bankAccounts,
                recurringExpenseService.getAll(),
                upcomingPaymentService.getAll()
        );
    }

    /** Completing twice is harmless: the original completion time is kept. */
    @Transactional
    public OnboardingStatusResponse complete() {

        StudentProfile profile = findProfile();
        Map<String, String> missing = findMissingRequirements(
                profile, fundingSourceService.getAll(), bankAccountService.getAll());

        if (!missing.isEmpty()) {
            throw new InvalidRequestException(
                    "Onboarding cannot be completed because required information is missing", missing);
        }

        if (!profile.isOnboardingCompleted()) {
            profile.markOnboardingCompleted();
        }

        return toStatus(profile, missing);
    }

    /**
     * The minimum needed to complete onboarding: a profile with both program dates, and either a
     * funding source with an estimated amount or a bank account (which always has a balance).
     */
    private Map<String, String> findMissingRequirements(
            StudentProfile profile,
            List<FundingSourceResponse> fundingSources,
            List<BankAccountResponse> bankAccounts) {

        Map<String, String> missing = new LinkedHashMap<>();

        if (profile == null) {
            missing.put("profile", "Please fill in your student profile");
        } else {
            if (profile.getProgramStartDate() == null) {
                missing.put("programStartDate", "Please add your program start date");
            }
            if (profile.getExpectedGraduationDate() == null) {
                missing.put("expectedGraduationDate", "Please add your expected graduation date");
            }
        }

        boolean hasFundingAmount = fundingSources.stream()
                .anyMatch(source -> source.estimatedAmount() != null);
        if (!hasFundingAmount && bankAccounts.isEmpty()) {
            missing.put("availableFunds", "Please add a bank account or a funding source with an estimated amount");
        }

        return missing;
    }

    private StudentProfile findProfile() {
        return studentProfileRepository.findByUserId(currentUserService.getCurrentUserId()).orElse(null);
    }

    private OnboardingStatusResponse toStatus(StudentProfile profile, Map<String, String> missing) {
        return new OnboardingStatusResponse(
                profile != null && profile.isOnboardingCompleted(),
                profile == null ? null : profile.getOnboardingCompletedAt(),
                missing
        );
    }
}
