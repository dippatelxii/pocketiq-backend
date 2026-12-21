package com.pocketiq.service;

import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.ScenarioChange;
import com.pocketiq.dto.ScenarioRequest;
import com.pocketiq.dto.ScenarioResult;
import com.pocketiq.entity.BankAccount;
import com.pocketiq.exception.InvalidRequestException;
import com.pocketiq.repository.BankAccountRepository;
import com.pocketiq.repository.FundingSourceRepository;
import com.pocketiq.repository.RecurringExpenseRepository;
import com.pocketiq.repository.UpcomingPaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a what-if scenario against the current student's saved data. It reads but never changes
 * anything: the scenario's changes exist only in the request and the result.
 */
@Service
public class ScenarioService {

    /** Same zone as DateRules, so "today" here matches the date checks in onboarding. */
    private static final ZoneId STUDENT_ZONE = ZoneId.of("America/Vancouver");
    private static final int DEFAULT_MONTHS = 6;
    private static final int MAX_MONTHS = 24;

    private final BankAccountRepository bankAccountRepository;
    private final FundingSourceRepository fundingSourceRepository;
    private final RecurringExpenseRepository recurringExpenseRepository;
    private final UpcomingPaymentRepository upcomingPaymentRepository;
    private final CurrentUserService currentUserService;
    private final CashFlowProjector projector;

    public ScenarioService(
            BankAccountRepository bankAccountRepository,
            FundingSourceRepository fundingSourceRepository,
            RecurringExpenseRepository recurringExpenseRepository,
            UpcomingPaymentRepository upcomingPaymentRepository,
            CurrentUserService currentUserService,
            CashFlowProjector projector) {
        this.bankAccountRepository = bankAccountRepository;
        this.fundingSourceRepository = fundingSourceRepository;
        this.recurringExpenseRepository = recurringExpenseRepository;
        this.upcomingPaymentRepository = upcomingPaymentRepository;
        this.currentUserService = currentUserService;
        this.projector = projector;
    }

    @Transactional(readOnly = true)
    public ScenarioResult run(ScenarioRequest request) {
        LocalDate from = LocalDate.now(STUDENT_ZONE);
        LocalDate to = request.projectUntil() != null ? request.projectUntil() : from.plusMonths(DEFAULT_MONTHS);
        validate(request, from, to);

        Long userId = currentUserService.getCurrentUserId();
        List<String> notes = new ArrayList<>();

        BigDecimal startingBalance = startingBalance(
                bankAccountRepository.findByStudentProfileUserIdOrderByIdAsc(userId), notes);
        List<ForecastItem> baselineItems = projector.baselineItems(
                fundingSourceRepository.findByStudentProfileUserIdOrderByIdAsc(userId),
                recurringExpenseRepository.findByStudentProfileUserIdOrderByIdAsc(userId),
                upcomingPaymentRepository.findByStudentProfileUserIdOrderByIdAsc(userId),
                from, to, notes);

        for (ScenarioChange change : request.changes()) {
            if (change.startDate().isAfter(to)) {
                notes.add(change.description().trim() + " starts after " + to
                        + ", so it does not affect this projection");
            }
        }
        List<ForecastItem> withChangeItems = new ArrayList<>(baselineItems);
        withChangeItems.addAll(projector.changeItems(request.changes(), from, to));

        Projection baseline = projector.project(startingBalance, baselineItems, from, to);
        Projection withChanges = projector.project(startingBalance, withChangeItems, from, to);

        return new ScenarioResult(
                baseline,
                withChanges,
                withChanges.endingBalance().subtract(baseline.endingBalance()),
                withChanges.shortfall(BigDecimal.ZERO),
                List.copyOf(notes));
    }

    /** The sum of every CAD account; the projection starts from this combined balance. */
    private BigDecimal startingBalance(List<BankAccount> accounts, List<String> notes) {
        if (accounts.isEmpty()) {
            notes.add("No bank accounts are saved, so the projection starts from $0.00");
        }
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (BankAccount account : accounts) {
            if (CashFlowProjector.CAD.equals(account.getCurrency())) {
                total = total.add(account.getCurrentBalance());
            } else {
                notes.add(account.getAccountName() + " was left out because it is not in CAD");
            }
        }
        return total;
    }

    /** Rules that annotations cannot express. All problems are reported together. */
    private void validate(ScenarioRequest request, LocalDate from, LocalDate to) {
        Map<String, String> errors = new LinkedHashMap<>();

        if (to.isBefore(from)) {
            errors.put("projectUntil", "Date cannot be in the past");
        } else if (to.isAfter(from.plusMonths(MAX_MONTHS))) {
            errors.put("projectUntil", "Projections can run at most " + MAX_MONTHS + " months ahead");
        }

        List<ScenarioChange> changes = request.changes();
        for (int i = 0; i < changes.size(); i++) {
            ScenarioChange change = changes.get(i);
            String field = "changes[" + i + "].";
            if (change.amount().signum() == 0) {
                errors.put(field + "amount", "Amount cannot be zero");
            } else if (!change.type().isRecurring() && change.amount().signum() < 0) {
                errors.put(field + "amount", "Amount must be positive");
            }
            if (change.startDate().isBefore(from)) {
                errors.put(field + "startDate", "Date cannot be in the past");
            }
            if (change.endDate() != null) {
                if (!change.type().isRecurring()) {
                    errors.put(field + "endDate", "Only recurring changes can have an end date");
                } else if (change.endDate().isBefore(change.startDate())) {
                    errors.put(field + "endDate", "End date must be on or after the start date");
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new InvalidRequestException("Please correct the highlighted fields", errors);
        }
    }
}
