package com.pocketiq.service;

import com.pocketiq.dto.DetectedBill;
import com.pocketiq.dto.RecurringBillsResponse;
import com.pocketiq.dto.StatementSpendingSummary;
import com.pocketiq.entity.User;
import com.pocketiq.repository.RecurringExpenseRepository;
import com.pocketiq.repository.StatementTransactionReader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * What the current student's uploaded statements say about their budget: the bills that repeat
 * and the average month. It only reads; nothing is saved or changed.
 */
@Service
public class StatementBudgetService {

    /** Same zone as the rest of the app's date checks. */
    private static final ZoneId STUDENT_ZONE = ZoneId.of("America/Vancouver");

    private final CurrentUserService currentUserService;
    private final StatementTransactionReader transactionReader;
    private final RecurringExpenseRepository recurringExpenseRepository;
    private final TransactionCleaner cleaner;
    private final RecurringBillDetector billDetector;
    private final StatementSpendingAnalyzer spendingAnalyzer;

    public StatementBudgetService(CurrentUserService currentUserService,
                                  StatementTransactionReader transactionReader,
                                  RecurringExpenseRepository recurringExpenseRepository,
                                  TransactionCleaner cleaner,
                                  RecurringBillDetector billDetector,
                                  StatementSpendingAnalyzer spendingAnalyzer) {
        this.currentUserService = currentUserService;
        this.transactionReader = transactionReader;
        this.recurringExpenseRepository = recurringExpenseRepository;
        this.cleaner = cleaner;
        this.billDetector = billDetector;
        this.spendingAnalyzer = spendingAnalyzer;
    }

    @Transactional(readOnly = true)
    public RecurringBillsResponse recurringBills() {
        User user = currentUserService.getCurrentUser();
        TransactionCleaner.Cleaned cleaned = cleaner.clean(transactionReader.findForUser(user.getEmail()));

        List<DetectedBill> bills = billDetector.markAlreadyTracked(
                billDetector.detect(cleaned.kept(), LocalDate.now(STUDENT_ZONE)),
                recurringExpenseRepository.findByStudentProfileUserIdOrderByIdAsc(user.getId()));

        BigDecimal untracked = bills.stream()
                .filter(bill -> bill.alreadyTrackedAs() == null)
                .map(DetectedBill::monthlyAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);

        List<String> notes = new ArrayList<>();
        if (cleaned.kept().isEmpty() && cleaned.transfers().isEmpty()) {
            notes.add("No bank statements are uploaded yet");
        } else if (bills.isEmpty()) {
            notes.add("No repeating bills were found. Bills need to appear at least twice, so upload two or more months of statements");
        }
        long tracked = bills.stream().filter(bill -> bill.alreadyTrackedAs() != null).count();
        if (tracked > 0) {
            notes.add(tracked == 1
                    ? "1 of these bills matches an expense you already entered, so it is not counted twice"
                    : tracked + " of these bills match expenses you already entered, so they are not counted twice");
        }

        return new RecurringBillsResponse(bills, untracked, cleaned.kept().size(), cleaned.transfers().size(), List.copyOf(notes));
    }

    @Transactional(readOnly = true)
    public StatementSpendingSummary spending() {
        User user = currentUserService.getCurrentUser();
        return spendingAnalyzer.summarize(cleaner.clean(transactionReader.findForUser(user.getEmail())));
    }
}
