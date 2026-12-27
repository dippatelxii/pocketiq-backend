package com.pocketiq.controller;

import com.pocketiq.dto.OnboardingResponse;
import com.pocketiq.dto.OnboardingStatusResponse;
import com.pocketiq.dto.StudentProfileRequest;
import com.pocketiq.dto.StudentProfileResponse;
import com.pocketiq.service.OnboardingService;
import com.pocketiq.service.StudentProfileService;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/onboarding")
@CrossOrigin(origins = "http://localhost:4200")
public class OnboardingController {

    private final OnboardingService onboardingService;
    private final StudentProfileService studentProfileService;

    public OnboardingController(
            OnboardingService onboardingService,
            StudentProfileService studentProfileService) {

        this.onboardingService = onboardingService;
        this.studentProfileService = studentProfileService;
    }

    @GetMapping
    public OnboardingResponse getOverview() {
        return onboardingService.getOverview();
    }

    @PostMapping("/complete")
    public OnboardingStatusResponse complete() {
        return onboardingService.complete();
    }

    @GetMapping("/profile")
    public StudentProfileResponse getProfile() {
        return studentProfileService.getProfile();
    }

    @PutMapping("/profile")
    public StudentProfileResponse saveProfile(@Valid @RequestBody StudentProfileRequest request) {
        return studentProfileService.saveProfile(request);
    }
}
