package com.pocketiq.controller;

import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.service.SpendingService;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/spending")
@CrossOrigin(origins = "http://localhost:4200")
public class SpendingController {

    private final SpendingService spendingService;

    public SpendingController(SpendingService spendingService) {
        this.spendingService = spendingService;
    }

    /** Spending per category in an average month, split into fixed and variable. */
    @GetMapping("/summary")
    public SpendingSummary summary() {
        return spendingService.summary();
    }
}
