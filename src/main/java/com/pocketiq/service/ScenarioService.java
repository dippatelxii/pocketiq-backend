package com.pocketiq.service;

import com.pocketiq.dto.ScenarioContextResponse;
import com.pocketiq.dto.ScenarioSimulationRequest;
import com.pocketiq.dto.ScenarioSimulationResponse;
import com.pocketiq.entity.BankAccount;
import com.pocketiq.entity.FundingSource;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.entity.UpcomingPayment;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;
import com.pocketiq.repository.BankAccountRepository;
import com.pocketiq.repository.FundingSourceRepository;
import com.pocketiq.repository.RecurringExpenseRepository;
import com.pocketiq.repository.UpcomingPaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class ScenarioService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final CurrentUserService currentUserService;
    private final BankAccountRepository accountRepository;
    private final FundingSourceRepository fundingRepository;
    private final RecurringExpenseRepository expenseRepository;
    private final UpcomingPaymentRepository paymentRepository;

    public ScenarioService(CurrentUserService currentUserService,
                           BankAccountRepository accountRepository,
                           FundingSourceRepository fundingRepository,
                           RecurringExpenseRepository expenseRepository,
                           UpcomingPaymentRepository paymentRepository) {
        this.currentUserService = currentUserService;
        this.accountRepository = accountRepository;
        this.fundingRepository = fundingRepository;
        this.expenseRepository = expenseRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public ScenarioContextResponse getContext() {
        Long userId = currentUserService.getCurrentUserId();
        List<ScenarioContextResponse.AccountOption> options = accountRepository.findByStudentProfileUserIdOrderByIdAsc(userId).stream()
                .map(a -> new ScenarioContextResponse.AccountOption(a.getId(), a.getAccountName(), a.getInstitutionName(),
                        a.getAccountType().name(), a.getCurrentBalance(), a.getCurrency()))
                .toList();
        return new ScenarioContextResponse(options);
    }

    @Transactional(readOnly = true)
    public ScenarioSimulationResponse simulate(ScenarioSimulationRequest request) {
        LocalDate today = LocalDate.now();
        if (request.dueDate().isBefore(today)) {
            throw new IllegalArgumentException("The scenario due date cannot be in the past.");
        }
        String currency = request.currency().toUpperCase();
        LocalDate projectionEnd = request.dueDate().plusMonths(6);
        Long userId = currentUserService.getCurrentUserId();
        List<BankAccount> accounts = accountRepository.findByStudentProfileUserIdOrderByIdAsc(userId);
        List<FundingSource> funding = fundingRepository.findByStudentProfileUserIdOrderByIdAsc(userId);
        List<RecurringExpense> expenses = expenseRepository.findByStudentProfileUserIdOrderByIdAsc(userId);
        List<UpcomingPayment> payments = paymentRepository.findByStudentProfileUserIdOrderByIdAsc(userId);

        BigDecimal startingBalance = accounts.stream()
                .filter(a -> currency.equalsIgnoreCase(a.getCurrency()))
                .filter(a -> !request.excludedAccountIds().contains(a.getId()))
                .map(BankAccount::getCurrentBalance).filter(v -> v != null)
                .reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);

        List<String> warnings = new ArrayList<>();
        if (accounts.stream().anyMatch(a -> !currency.equalsIgnoreCase(a.getCurrency())))
            warnings.add("Accounts in other currencies were excluded; no foreign-exchange conversion was assumed.");
        if (accounts.stream().anyMatch(a -> request.excludedAccountIds().contains(a.getId())))
            warnings.add("One or more accounts were excluded from accessible cash as requested.");
        if (funding.stream().anyMatch(f -> f.getEstimatedAmount() != null && f.getNextExpectedDate() == null))
            warnings.add("Some funding sources have no next expected date and were not projected.");
        if (funding.stream().anyMatch(f -> f.getSourceType() == FundingSourceType.GIC))
            warnings.add("GIC funding records are not counted as new income because the balance may already be represented in an account. If a GIC matures and becomes accessible, record that release separately.");
        if (expenses.stream().anyMatch(e -> e.getNextDueDate() == null))
            warnings.add("Some recurring expenses have no next due date and were not projected.");
        if (payments.stream().anyMatch(p -> !p.isPaid() && !currency.equalsIgnoreCase(p.getCurrency())))
            warnings.add("Upcoming payments in other currencies were excluded from this projection.");
        if (funding.stream().anyMatch(f -> f.getFrequency() == FundingFrequency.IRREGULAR && f.isRecurring()))
            warnings.add("Irregular recurring funding was counted only when a next expected date was provided; later dates cannot be predicted reliably.");

        List<RecurringExpense> eligibleVariable = expenses.stream()
                .filter(e -> currency.equalsIgnoreCase(e.getCurrency()))
                .filter(e -> e.getExpenseType() != null && e.getExpenseType().name().equals("VARIABLE"))
                .filter(e -> e.getAmount() != null && e.getAmount().compareTo(BigDecimal.ZERO) > 0)
                .filter(e -> e.getNextDueDate() != null)
                .toList();

        List<ScenarioSimulationResponse.Plan> plans = new ArrayList<>();
        plans.add(buildPlan("baseline", "Keep current budget", "No existing expense changes. Shows the impact of the new payment on the current plan.", 0,
                request, currency, today, projectionEnd, startingBalance, funding, expenses, payments, eligibleVariable));
        if (!eligibleVariable.isEmpty()) {
            plans.add(buildPlan("moderate", "Moderate adjustment", "Illustrative 10% reduction to recorded variable expenses only. Review whether each change is realistic before using it.", 10,
                    request, currency, today, projectionEnd, startingBalance, funding, expenses, payments, eligibleVariable));
            plans.add(buildPlan("stronger", "Stronger adjustment", "Illustrative 20% reduction to recorded variable expenses only. This is a comparison, not a recommendation to cut essential spending.", 20,
                    request, currency, today, projectionEnd, startingBalance, funding, expenses, payments, eligibleVariable));
        } else {
            warnings.add("No expenses are marked VARIABLE, so automatic adjustment examples were not generated. You can still assess affordability using the baseline plan.");
        }

        return new ScenarioSimulationResponse(request.title(), request.amount(), currency, today, projectionEnd,
                startingBalance, request.protectedReserve(), List.copyOf(warnings), List.copyOf(plans));
    }

    private ScenarioSimulationResponse.Plan buildPlan(String id, String name, String explanation, int reduction,
            ScenarioSimulationRequest request, String currency, LocalDate start, LocalDate end,
            BigDecimal startingBalance, List<FundingSource> funding, List<RecurringExpense> expenses,
            List<UpcomingPayment> payments, List<RecurringExpense> variableExpenses) {
        List<Event> events = new ArrayList<>();
        for (FundingSource source : funding) {
            // A GIC is an asset already represented by a bank/account balance, not new income.
            // Counting it again as a dated inflow can double-count funds, especially when the
            // related account is excluded from accessible cash for this scenario.
            if (source.getSourceType() == FundingSourceType.GIC) continue;
            if (!currency.equalsIgnoreCase(source.getCurrency()) || source.getEstimatedAmount() == null || source.getNextExpectedDate() == null) continue;
            if (source.getEstimatedAmount().signum() <= 0) continue;
            if (!source.isRecurring() || source.getFrequency() == null || source.getFrequency() == FundingFrequency.ONE_TIME || source.getFrequency() == FundingFrequency.IRREGULAR) {
                addEvent(events, source.getNextExpectedDate(), end, source.getEstimatedAmount(), "Income: " + safeName(source.getDescription(), source.getSourceType().name()), "INCOME");
            } else {
                LocalDate date = source.getNextExpectedDate();
                while (!date.isAfter(end)) {
                    if (!date.isBefore(start)) addEvent(events, date, end, source.getEstimatedAmount(), "Income: " + safeName(source.getDescription(), source.getSourceType().name()), "INCOME");
                    date = advance(date, source.getFrequency().name());
                }
            }
        }
        for (RecurringExpense expense : expenses) {
            if (!currency.equalsIgnoreCase(expense.getCurrency()) || expense.getAmount() == null || expense.getNextDueDate() == null) continue;
            BigDecimal amount = expense.getAmount();
            if (reduction > 0 && expense.getExpenseType() != null && expense.getExpenseType().name().equals("VARIABLE")) {
                amount = amount.multiply(BigDecimal.valueOf(100L - reduction)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            }
            LocalDate date = expense.getNextDueDate();
            while (!date.isAfter(end)) {
                if (!date.isBefore(start)) addEvent(events, date, end, amount.negate(), "Expense: " + expense.getExpenseName(), "EXPENSE");
                date = advance(date, expense.getFrequency().name());
            }
        }
        for (UpcomingPayment payment : payments) {
            if (!payment.isPaid() && currency.equalsIgnoreCase(payment.getCurrency()) && !payment.getDueDate().isBefore(start) && !payment.getDueDate().isAfter(end))
                events.add(new Event(payment.getDueDate(), payment.getAmount().negate(), "Existing payment: " + payment.getPaymentName(), "PAYMENT", 1));
        }
        events.add(new Event(request.dueDate(), request.amount().negate(), request.title(), "SCENARIO", 1));
        events.sort(Comparator.comparing(Event::date).thenComparingInt(Event::priority));

        BigDecimal balance = startingBalance;
        BigDecimal lowest = balance;
        LocalDate lowestDate = start;
        BigDecimal dueDateBalance = request.dueDate().equals(start) ? balance : null;
        List<ScenarioSimulationResponse.TimelinePoint> timeline = new ArrayList<>();
        for (Event event : events) {
            balance = balance.add(event.amount()).setScale(2, RoundingMode.HALF_UP);
            if (balance.compareTo(lowest) < 0) { lowest = balance; lowestDate = event.date(); }
            if (event.date().equals(request.dueDate())) dueDateBalance = balance;
            timeline.add(new ScenarioSimulationResponse.TimelinePoint(event.date(), event.description(), event.kind(), event.amount(), balance));
        }
        if (dueDateBalance == null) {
            dueDateBalance = startingBalance;
            for (ScenarioSimulationResponse.TimelinePoint point : timeline) if (!point.date().isAfter(request.dueDate())) dueDateBalance = point.projectedBalance();
        }
        BigDecimal monthlySavings = eligibleVariableSavings(variableExpenses, reduction);
        List<ScenarioSimulationResponse.VariableExpenseAdjustment> adjustments = variableExpenseAdjustments(variableExpenses, reduction);
        BigDecimal shortfall = request.protectedReserve().subtract(lowest).max(ZERO).setScale(2, RoundingMode.HALF_UP);
        boolean aboveReserve = lowest.compareTo(request.protectedReserve()) >= 0;
        boolean nonNegative = lowest.compareTo(ZERO) >= 0;
        List<String> insights = new ArrayList<>();
        if (nonNegative) insights.add("The projected accessible balance does not go below zero in this timeline.");
        else insights.add("The projection becomes negative. The student needs additional confirmed funds, a different payment arrangement, or a revised plan.");
        if (aboveReserve) insights.add("The projected balance stays at or above the protected reserve.");
        else insights.add("The plan falls below the protected reserve by " + shortfall + " " + currency + ".");
        if (reduction > 0) insights.add("This comparison assumes a " + reduction + "% reduction across recorded variable expenses; fixed expenses remain unchanged.");
        if (timeline.isEmpty()) insights.add("No dated income or expense events were available in the projection window; verify missing dates in the financial profile.");
        return new ScenarioSimulationResponse.Plan(id, name, explanation, reduction, monthlySavings,
                dueDateBalance.setScale(2, RoundingMode.HALF_UP), lowest.setScale(2, RoundingMode.HALF_UP), lowestDate,
                balance.setScale(2, RoundingMode.HALF_UP), shortfall, aboveReserve, nonNegative, List.copyOf(insights), adjustments, List.copyOf(timeline));
    }


    private List<ScenarioSimulationResponse.VariableExpenseAdjustment> variableExpenseAdjustments(
            List<RecurringExpense> expenses, int reduction) {
        List<ScenarioSimulationResponse.VariableExpenseAdjustment> adjustments = new ArrayList<>();
        for (RecurringExpense expense : expenses) {
            BigDecimal currentMonthly = monthlyEquivalent(expense.getAmount(), expense.getFrequency());
            BigDecimal savings = currentMonthly.multiply(BigDecimal.valueOf(reduction))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal adjustedMonthly = currentMonthly.subtract(savings).setScale(2, RoundingMode.HALF_UP);
            adjustments.add(new ScenarioSimulationResponse.VariableExpenseAdjustment(
                    safeName(expense.getExpenseName(), "Variable expense"),
                    currentMonthly, adjustedMonthly, savings));
        }
        return List.copyOf(adjustments);
    }

    private BigDecimal monthlyEquivalent(BigDecimal amount, ExpenseFrequency frequency) {
        BigDecimal factor = switch (frequency) {
            case WEEKLY -> BigDecimal.valueOf(52).divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
            case BIWEEKLY -> BigDecimal.valueOf(26).divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
            case YEARLY -> BigDecimal.ONE.divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
            case MONTHLY -> BigDecimal.ONE;
        };
        return amount.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal eligibleVariableSavings(List<RecurringExpense> expenses, int reduction) {
        if (reduction == 0) return ZERO;
        BigDecimal monthly = ZERO;
        for (RecurringExpense expense : expenses) {
            BigDecimal amount = expense.getAmount().multiply(BigDecimal.valueOf(reduction)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal factor = switch (expense.getFrequency()) {
                case WEEKLY -> BigDecimal.valueOf(52).divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
                case BIWEEKLY -> BigDecimal.valueOf(26).divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
                case YEARLY -> BigDecimal.ONE.divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);
                case MONTHLY -> BigDecimal.ONE;
            };
            monthly = monthly.add(amount.multiply(factor));
        }
        return monthly.setScale(2, RoundingMode.HALF_UP);
    }

    private void addEvent(List<Event> events, LocalDate date, LocalDate end, BigDecimal amount, String description, String kind) {
        if (date != null && !date.isBefore(LocalDate.now()) && !date.isAfter(end))
            events.add(new Event(date, amount, description, kind, kind.equals("INCOME") ? 0 : 1));
    }

    private LocalDate advance(LocalDate date, String frequency) {
        return switch (frequency) {
            case "WEEKLY" -> date.plusWeeks(1);
            case "BIWEEKLY" -> date.plusWeeks(2);
            case "YEARLY" -> date.plusYears(1);
            default -> date.plusMonths(1);
        };
    }

    private String safeName(String value, String fallback) { return value == null || value.isBlank() ? fallback : value; }
    private record Event(LocalDate date, BigDecimal amount, String description, String kind, int priority) {}
}
