package com.pocketiq.service;

import com.pocketiq.dto.ComparisonRequest;
import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.NamedScenario;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.RebudgetPlan;
import com.pocketiq.dto.ScenarioChange;
import com.pocketiq.dto.ScenarioComparison;
import com.pocketiq.dto.ScenarioRequest;
import com.pocketiq.dto.ScenarioResult;
import com.pocketiq.dto.ScenarioSummary;
import com.pocketiq.dto.SpendingSummary;
import com.pocketiq.entity.BankAccount;
import com.pocketiq.entity.RecurringExpense;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs what-if scenarios against the current student's saved data. It reads but never changes
 * anything: the scenarios' changes exist only in the request and the result.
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
    private final SpendingAnalyzer spendingAnalyzer;
    private final RebudgetPlanner rebudgetPlanner;

    public ScenarioService(
            BankAccountRepository bankAccountRepository,
            FundingSourceRepository fundingSourceRepository,
            RecurringExpenseRepository recurringExpenseRepository,
            UpcomingPaymentRepository upcomingPaymentRepository,
            CurrentUserService currentUserService,
            CashFlowProjector projector,
            SpendingAnalyzer spendingAnalyzer,
            RebudgetPlanner rebudgetPlanner) {
        this.bankAccountRepository = bankAccountRepository;
        this.fundingSourceRepository = fundingSourceRepository;
        this.recurringExpenseRepository = recurringExpenseRepository;
        this.upcomingPaymentRepository = upcomingPaymentRepository;
        this.currentUserService = currentUserService;
        this.projector = projector;
        this.spendingAnalyzer = spendingAnalyzer;
        this.rebudgetPlanner = rebudgetPlanner;
    }

    @Transactional(readOnly = true)
    public ScenarioResult run(ScenarioRequest request) {
        LocalDate from = LocalDate.now(STUDENT_ZONE);
        LocalDate to = until(request.projectUntil(), from);

        Map<String, String> errors = new LinkedHashMap<>();
        validateUntil(to, from, errors);
        validateChanges(request.changes(), "changes", from, errors);
        throwIfAny(errors);

        Baseline baseline = loadBaseline(from, to);
        List<String> notes = new ArrayList<>(baseline.notes());
        Outcome outcome = evaluate(baseline, request.changes(), "", notes);

        return new ScenarioResult(
                baseline.projection(),
                outcome.projection(),
                outcome.projection().endingBalance().subtract(baseline.projection().endingBalance()),
                outcome.projection().shortfall(BigDecimal.ZERO),
                outcome.plan(),
                List.copyOf(notes));
    }

    @Transactional(readOnly = true)
    public ScenarioComparison compare(ComparisonRequest request) {
        LocalDate from = LocalDate.now(STUDENT_ZONE);
        LocalDate to = until(request.projectUntil(), from);

        Map<String, String> errors = new LinkedHashMap<>();
        validateUntil(to, from, errors);
        Set<String> names = new HashSet<>();
        List<NamedScenario> scenarios = request.scenarios();
        for (int i = 0; i < scenarios.size(); i++) {
            String field = "scenarios[" + i + "]";
            if (!names.add(scenarios.get(i).name().trim().toLowerCase())) {
                errors.put(field + ".name", "Each scenario needs a different name");
            }
            validateChanges(scenarios.get(i).changes(), field + ".changes", from, errors);
        }
        throwIfAny(errors);

        Baseline baseline = loadBaseline(from, to);
        List<String> notes = new ArrayList<>(baseline.notes());
        List<ScenarioSummary> summaries = new ArrayList<>();
        for (NamedScenario scenario : scenarios) {
            String name = scenario.name().trim();
            Outcome outcome = evaluate(baseline, scenario.changes(), name + ": ", notes);
            Projection projection = outcome.projection();
            summaries.add(new ScenarioSummary(
                    name,
                    projection.endingBalance(),
                    projection.endingBalance().subtract(baseline.projection().endingBalance()),
                    projection.lowestBalance(),
                    projection.runsOutOn(),
                    projection.shortfall(BigDecimal.ZERO),
                    outcome.plan().monthlySaving(),
                    outcome.plan().remainingShortfall()));
        }

        String safest = summaries.stream()
                .min(Comparator.comparing(ScenarioSummary::shortfall)
                        .thenComparing(ScenarioSummary::endingBalance, Comparator.reverseOrder()))
                .map(ScenarioSummary::name)
                .orElse(null);

        return new ScenarioComparison(baseline.projection(), List.copyOf(summaries), safest, List.copyOf(notes));
    }

    // --- Shared steps ---

    /** Everything a scenario is measured against, read from the database once per request. */
    private record Baseline(BigDecimal startingBalance, List<ForecastItem> items, Projection projection,
                            SpendingSummary spending, List<String> notes) {
    }

    private record Outcome(Projection projection, RebudgetPlan plan) {
    }

    private Baseline loadBaseline(LocalDate from, LocalDate to) {
        Long userId = currentUserService.getCurrentUserId();
        List<String> notes = new ArrayList<>();
        List<RecurringExpense> expenses = recurringExpenseRepository.findByStudentProfileUserIdOrderByIdAsc(userId);

        BigDecimal startingBalance = startingBalance(
                bankAccountRepository.findByStudentProfileUserIdOrderByIdAsc(userId), notes);
        List<ForecastItem> items = projector.baselineItems(
                fundingSourceRepository.findByStudentProfileUserIdOrderByIdAsc(userId),
                expenses,
                upcomingPaymentRepository.findByStudentProfileUserIdOrderByIdAsc(userId),
                from, to, notes);

        // The projector has already noted expenses it left out, so the summary's own notes are not repeated
        return new Baseline(startingBalance, items, projector.project(startingBalance, items, from, to),
                spendingAnalyzer.summarize(expenses), notes);
    }

    private Outcome evaluate(Baseline baseline, List<ScenarioChange> changes, String notePrefix, List<String> notes) {
        Projection base = baseline.projection();
        for (ScenarioChange change : changes) {
            if (change.startDate().isAfter(base.to())) {
                notes.add(notePrefix + change.description().trim() + " starts after " + base.to()
                        + ", so it does not affect this projection");
            }
        }
        List<ForecastItem> items = new ArrayList<>(baseline.items());
        items.addAll(projector.changeItems(changes, base.from(), base.to()));
        Projection projection = projector.project(baseline.startingBalance(), items, base.from(), base.to());
        return new Outcome(projection, rebudgetPlanner.plan(projection, items, baseline.spending()));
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

    // --- Validation: rules that annotations cannot express. All problems are reported together. ---

    private static LocalDate until(LocalDate projectUntil, LocalDate from) {
        return projectUntil != null ? projectUntil : from.plusMonths(DEFAULT_MONTHS);
    }

    private static void validateUntil(LocalDate to, LocalDate from, Map<String, String> errors) {
        if (to.isBefore(from)) {
            errors.put("projectUntil", "Date cannot be in the past");
        } else if (to.isAfter(from.plusMonths(MAX_MONTHS))) {
            errors.put("projectUntil", "Projections can run at most " + MAX_MONTHS + " months ahead");
        }
    }

    private static void validateChanges(List<ScenarioChange> changes, String prefix, LocalDate from,
                                        Map<String, String> errors) {
        for (int i = 0; i < changes.size(); i++) {
            ScenarioChange change = changes.get(i);
            String field = prefix + "[" + i + "].";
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
    }

    private static void throwIfAny(Map<String, String> errors) {
        if (!errors.isEmpty()) {
            throw new InvalidRequestException("Please correct the highlighted fields", errors);
        }
    }
}
