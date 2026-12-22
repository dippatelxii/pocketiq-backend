package com.pocketiq.service;

import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.repository.RecurringExpenseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The current student's spending in an average month, from the expenses saved in onboarding. */
@Service
public class SpendingService {

    private final RecurringExpenseRepository recurringExpenseRepository;
    private final CurrentUserService currentUserService;
    private final SpendingAnalyzer spendingAnalyzer;

    public SpendingService(RecurringExpenseRepository recurringExpenseRepository,
                           CurrentUserService currentUserService,
                           SpendingAnalyzer spendingAnalyzer) {
        this.recurringExpenseRepository = recurringExpenseRepository;
        this.currentUserService = currentUserService;
        this.spendingAnalyzer = spendingAnalyzer;
    }

    @Transactional(readOnly = true)
    public SpendingSummary summary() {
        return spendingAnalyzer.summarize(
                recurringExpenseRepository.findByStudentProfileUserIdOrderByIdAsc(currentUserService.getCurrentUserId()));
    }
}
