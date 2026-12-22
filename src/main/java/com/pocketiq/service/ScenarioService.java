package com.pocketiq.service;

import com.pocketiq.dto.ScenarioContextResponse;
import com.pocketiq.dto.ScenarioSimulationRequest;
import com.pocketiq.dto.ScenarioSimulationResponse;
import com.pocketiq.dto.ScenarioComparisonResponse;
import com.pocketiq.parser.persistence.entity.BankStatementTransactionEntity;
import com.pocketiq.parser.persistence.repository.BankStatementTransactionRepository;
import com.pocketiq.enums.ExpenseCategory;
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
    private final BankStatementTransactionRepository statementTransactionRepository;

    public ScenarioService(CurrentUserService currentUserService,
                           BankAccountRepository accountRepository,
                           FundingSourceRepository fundingRepository,
                           RecurringExpenseRepository expenseRepository,
                           UpcomingPaymentRepository paymentRepository,
                           BankStatementTransactionRepository statementTransactionRepository) {
        this.currentUserService = currentUserService;
        this.accountRepository = accountRepository;
        this.fundingRepository = fundingRepository;
        this.expenseRepository = expenseRepository;
        this.paymentRepository = paymentRepository;
        this.statementTransactionRepository = statementTransactionRepository;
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
        String userEmail = currentUserService.getCurrentUser().getEmail();
        List<BankAccount> accounts = accountRepository.findByStudentProfileUserIdOrderByIdAsc(userId);
        List<FundingSource> funding = fundingRepository.findByStudentProfileUserIdOrderByIdAsc(userId);
        List<RecurringExpense> expenses = expenseRepository.findByStudentProfileUserIdOrderByIdAsc(userId).stream()
                .filter(e -> currency.equalsIgnoreCase(e.getCurrency())).toList();
        List<UpcomingPayment> payments = paymentRepository.findByStudentProfileUserIdOrderByIdAsc(userId);

        // Use the latest saved account balances, excluding accounts the user explicitly excludes.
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
        java.time.LocalDateTime oldestBalanceUpdate = accounts.stream()
                .filter(a -> currency.equalsIgnoreCase(a.getCurrency()))
                .filter(a -> !request.excludedAccountIds().contains(a.getId()))
                .map(BankAccount::getBalanceUpdatedAt).filter(java.util.Objects::nonNull)
                .min(java.time.LocalDateTime::compareTo).orElse(null);
        if (oldestBalanceUpdate != null && oldestBalanceUpdate.toLocalDate().isBefore(today.minusDays(30)))
            warnings.add("At least one included account balance was last updated more than 30 days ago. Refresh account balances before relying on this projection.");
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

        // Pull the same corrected, rule-aware statement data used by Planned vs Actual.
        ScenarioComparisonResponse comparison = getPlannedVsActual(currency, null);
        java.util.Map<String, ScenarioComparisonResponse.CategoryComparison> comparisonByCategory = new java.util.HashMap<>();
        comparison.categories().forEach(row -> comparisonByCategory.put(row.category(), row));
        java.util.Map<String, BigDecimal> manualMonthly = new java.util.HashMap<>();
        java.util.Map<String, BigDecimal> fixedMonthly = new java.util.HashMap<>();
        for (ExpenseCategory category : ExpenseCategory.values()) {
            manualMonthly.put(category.name(), ZERO);
            fixedMonthly.put(category.name(), ZERO);
        }
        for (RecurringExpense expense : expenses) {
            if (expense.getAmount() == null || expense.getFrequency() == null || expense.getCategory() == null) continue;
            String key = expense.getCategory().name();
            BigDecimal monthly = monthlyEquivalent(expense.getAmount(), expense.getFrequency());
            manualMonthly.merge(key, monthly, BigDecimal::add);
            if (expense.getExpenseType() != null && expense.getExpenseType().name().equals("FIXED"))
                fixedMonthly.merge(key, monthly, BigDecimal::add);
        }

        List<ScenarioSimulationResponse.SpendingAssumption> assumptions = new ArrayList<>();
        java.util.Map<String, BigDecimal> variableMonthlyTargets = new java.util.LinkedHashMap<>();
        for (ExpenseCategory category : ExpenseCategory.values()) {
            String key = category.name();
            ScenarioComparisonResponse.CategoryComparison observed = comparisonByCategory.get(key);
            BigDecimal observedAverage = observed == null || observed.actualMonthlyAverage() == null ? ZERO : observed.actualMonthlyAverage();
            int transactionCount = observed == null ? 0 : observed.transactionCount();
            BigDecimal planned = manualMonthly.getOrDefault(key, ZERO);
            BigDecimal defaultTotal = observedAverage.signum() > 0 ? observedAverage : planned;
            BigDecimal selectedTotal = request.categoryMonthlyTargets().containsKey(key)
                    ? request.categoryMonthlyTargets().get(key) : defaultTotal;
            if (selectedTotal == null || selectedTotal.signum() < 0) selectedTotal = ZERO;
            BigDecimal fixed = fixedMonthly.getOrDefault(key, ZERO);
            BigDecimal suggestedVariable = defaultTotal.subtract(fixed).max(ZERO).setScale(2, RoundingMode.HALF_UP);
            BigDecimal selectedVariable = selectedTotal.subtract(fixed).max(ZERO).setScale(2, RoundingMode.HALF_UP);
            variableMonthlyTargets.put(key, selectedVariable);
            if (planned.signum() > 0 || observedAverage.signum() > 0 || selectedTotal.signum() > 0 || transactionCount > 0) {
                String source = observedAverage.signum() > 0 && request.categoryMonthlyTargets().containsKey(key)
                        ? "User-adjusted target informed by statement history"
                        : observedAverage.signum() > 0 ? "Statement history average; user may adjust"
                        : planned.signum() > 0 ? "Manual budget; user may adjust" : "User-entered target";
                assumptions.add(new ScenarioSimulationResponse.SpendingAssumption(key, planned, observedAverage,
                        fixed, suggestedVariable, selectedVariable, transactionCount, source));
            }
        }

        List<RecurringExpense> fixedExpenses = expenses.stream()
                .filter(e -> e.getExpenseType() != null && e.getExpenseType().name().equals("FIXED"))
                .filter(e -> e.getAmount() != null && e.getAmount().signum() > 0 && e.getNextDueDate() != null)
                .toList();
        List<ScenarioSimulationResponse.Plan> plans = new ArrayList<>();
        plans.add(buildPlan("baseline", "Keep current budget", "Uses your latest saved account balances, dated funding, fixed commitments and editable monthly spending assumptions.",
                0, request, currency, today, projectionEnd, startingBalance, funding, fixedExpenses, payments, variableMonthlyTargets));
        if (variableMonthlyTargets.values().stream().anyMatch(v -> v.signum() > 0)) {
            plans.add(buildPlan("moderate", "Moderate adjustment", "Illustrative 10% reduction to the editable variable-spending assumptions. Fixed commitments remain unchanged.",
                    10, request, currency, today, projectionEnd, startingBalance, funding, fixedExpenses, payments, variableMonthlyTargets));
            plans.add(buildPlan("stronger", "Stronger adjustment", "Illustrative 20% reduction to the editable variable-spending assumptions. This is a comparison, not a recommendation to cut essential spending.",
                    20, request, currency, today, projectionEnd, startingBalance, funding, fixedExpenses, payments, variableMonthlyTargets));
        } else {
            warnings.add("No variable-spending assumptions are available. Add statement history or monthly targets to compare adjustment scenarios.");
        }
        if (!comparison.hasStatementData())
            warnings.add("No statement history was available; defaults use your manual recurring budgets. You can edit every monthly target.");
        else
            warnings.add("Statement averages use corrected transaction categories, exclude flagged transactions and verified duplicate/transfer rows, and are divided across the represented calendar months.");

        return new ScenarioSimulationResponse(request.title(), request.amount(), currency, today, projectionEnd,
                startingBalance, request.protectedReserve(), List.copyOf(warnings), List.copyOf(assumptions), List.copyOf(plans));
    }

    @Transactional(readOnly = true)
    public ScenarioComparisonResponse getPlannedVsActual(String currency, java.time.YearMonth selectedMonth) {
        Long userId = currentUserService.getCurrentUserId();
        String userEmail = currentUserService.getCurrentUser().getEmail();
        String normalizedCurrency = currency == null || currency.isBlank() ? "CAD" : currency.toUpperCase();
        List<BankStatementTransactionEntity> transactions =
                statementTransactionRepository.findByUserIdOrderByTxDateAsc(userEmail);

        List<RecurringExpense> plannedExpenses = expenseRepository.findByStudentProfileUserIdOrderByIdAsc(userId).stream()
                .filter(e -> normalizedCurrency.equalsIgnoreCase(e.getCurrency())).toList();

        java.util.Map<String, BigDecimal> planned = new java.util.LinkedHashMap<>();
        java.util.Map<String, BigDecimal> actual = new java.util.LinkedHashMap<>();
        java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
        java.util.Map<String, List<ScenarioComparisonResponse.TransactionDetail>> details =
                new java.util.LinkedHashMap<>();
        java.util.Map<String, BigDecimal> upcomingAmounts = new java.util.LinkedHashMap<>();
        java.util.Map<String, LocalDate> upcomingDates = new java.util.LinkedHashMap<>();

        for (ExpenseCategory category : ExpenseCategory.values()) {
            planned.put(category.name(), ZERO);
            actual.put(category.name(), ZERO);
            counts.put(category.name(), 0);
            details.put(category.name(), new ArrayList<>());
            upcomingAmounts.put(category.name(), ZERO);
        }

        LocalDate today = LocalDate.now();
        for (RecurringExpense expense : plannedExpenses) {
            if (expense.getAmount() == null || expense.getFrequency() == null || expense.getCategory() == null) continue;
            String category = expense.getCategory().name();
            planned.merge(category, monthlyEquivalent(expense.getAmount(), expense.getFrequency()), BigDecimal::add);
            LocalDate dueDate = expense.getNextDueDate();
            if (dueDate != null && !dueDate.isBefore(today)
                    && (upcomingDates.get(category) == null || dueDate.isBefore(upcomingDates.get(category)))) {
                upcomingDates.put(category, dueDate);
                upcomingAmounts.put(category, expense.getAmount());
            }
        }

        List<BankStatementTransactionEntity> uniqueTransactions = new ArrayList<>();
        java.util.Map<String, Long> seenTransactions = new java.util.HashMap<>();
        int duplicateRows = 0;
        for (BankStatementTransactionEntity tx : transactions) {
            String key = transactionFingerprint(tx);
            Long statementId = tx.getStatement() == null ? null : tx.getStatement().getId();
            Long previousStatementId = key == null ? null : seenTransactions.get(key);
            if (previousStatementId != null && statementId != null && !previousStatementId.equals(statementId)) {
                duplicateRows++;
                continue;
            }
            if (key != null && statementId != null) seenTransactions.putIfAbsent(key, statementId);
            uniqueTransactions.add(tx);
        }

        Set<Long> matchedTransferIds = findMatchedTransferIds(uniqueTransactions);
        LocalDate first = null;
        LocalDate last = null;
        int transfers = 0;
        int nonActivity = 0;
        int spendingCount = 0;
        BigDecimal totalSpending = ZERO;

        for (BankStatementTransactionEntity tx : uniqueTransactions) {
            if (tx.getTxDate() == null) { nonActivity++; continue; }
            String description = tx.getDescription() == null ? "" :
                    tx.getDescription().toLowerCase(java.util.Locale.ROOT);
            if (isNonActivityRow(description)) { nonActivity++; continue; }
            if (tx.isExcludedFromSpending()) { transfers++; continue; }
            if (matchedTransferIds.contains(tx.getId())) { transfers++; continue; }
            if (selectedMonth != null && !java.time.YearMonth.from(tx.getTxDate()).equals(selectedMonth)) continue;

            BigDecimal withdrawal = tx.getWithdrawals();
            if (withdrawal == null || withdrawal.signum() <= 0) continue;

            first = first == null || tx.getTxDate().isBefore(first) ? tx.getTxDate() : first;
            last = last == null || tx.getTxDate().isAfter(last) ? tx.getTxDate() : last;

            String category = tx.getCategory();
            if (category == null || category.isBlank()) category = classifyExpense(description);
            try { ExpenseCategory.valueOf(category); } catch (IllegalArgumentException ex) { category = classifyExpense(description); }
            actual.merge(category, withdrawal, BigDecimal::add);
            counts.merge(category, 1, Integer::sum);
            String bank = tx.getStatement() == null ? "Unknown bank" :
                    (tx.getStatement().getBankCode() == null ? "Unknown bank" : tx.getStatement().getBankCode());
            details.get(category).add(new ScenarioComparisonResponse.TransactionDetail(
                    tx.getTxDate(), tx.getDescription(), withdrawal.setScale(2, RoundingMode.HALF_UP), bank));
            totalSpending = totalSpending.add(withdrawal);
            spendingCount++;
        }

        int months = first == null || last == null ? 0
                : (last.getYear() - first.getYear()) * 12 + last.getMonthValue() - first.getMonthValue() + 1;
        int coveredDays = first == null || last == null ? 0
                : (int) java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1;
        int divisor = selectedMonth != null ? 1 : Math.max(months, 1);

        List<ScenarioComparisonResponse.CategoryComparison> rows = new ArrayList<>();
        for (ExpenseCategory category : ExpenseCategory.values()) {
            String key = category.name();
            BigDecimal total = actual.get(key).setScale(2, RoundingMode.HALF_UP);
            BigDecimal average = total.divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_UP);
            BigDecimal budget = planned.get(key).setScale(2, RoundingMode.HALF_UP);
            LocalDate nextDue = upcomingDates.get(key);
            BigDecimal nextDueAmount = upcomingAmounts.get(key).setScale(2, RoundingMode.HALF_UP);
            String status;
            if (total.signum() > 0) status = "RECORDED_SPENDING";
            else if (nextDue != null) status = "UPCOMING";
            else status = "NO_MATCHING_TRANSACTIONS";
            rows.add(new ScenarioComparisonResponse.CategoryComparison(
                    key, budget, total, average,
                    average.subtract(budget).setScale(2, RoundingMode.HALF_UP),
                    counts.get(key), nextDueAmount, nextDue, status,
                    List.copyOf(details.get(key))));
        }

        List<String> notes = new ArrayList<>();
        notes.add("Statement withdrawals are treated as actual spending; deposits are not treated as spending.");
        notes.add("Only transfers matched by amount, date proximity and different statement accounts are excluded. Unmatched e-transfers remain spending until verified.");
        if (selectedMonth != null) {
            notes.add("Showing eligible transactions dated in " + selectedMonth + " only. Category actual totals and monthly averages both reflect this selected month.");
        } else if (months == 0) {
            notes.add("No dated spending transactions were found in the uploaded statements.");
        } else if (months == 1) {
            notes.add("Only one calendar month is represented; this average may not reflect a normal month.");
        } else {
            notes.add("Actual monthly averages divide eligible spending by the number of calendar months represented.");
        }
        notes.add("A future due date is a reminder only; it does not hide transactions already recorded.");
        notes.add("No matching transaction does not prove that a bill was paid or unpaid. Check cash purchases and statements that have not been uploaded.");

        return new ScenarioComparisonResponse(
                !transactions.isEmpty(), first, last, months, coveredDays,
                uniqueTransactions.size(), spendingCount, transfers, duplicateRows, nonActivity,
                totalSpending.setScale(2, RoundingMode.HALF_UP), List.copyOf(rows), List.copyOf(notes));
    }

    private String transactionFingerprint(BankStatementTransactionEntity tx) {
        if (tx.getTxDate() == null || tx.getStatement() == null) return null;
        String bank = tx.getStatement().getBankCode() == null ? "" : tx.getStatement().getBankCode().toUpperCase(java.util.Locale.ROOT);
        String description = tx.getDescription() == null ? "" : tx.getDescription().trim().toLowerCase(java.util.Locale.ROOT).replaceAll("\\s+", " ");
        return bank + "|" + tx.getTxDate() + "|" + description + "|" + tx.getWithdrawals() + "|" + tx.getDeposits();
    }

    private Set<Long> findMatchedTransferIds(List<BankStatementTransactionEntity> transactions) {
        Set<Long> matched = new HashSet<>();
        for (BankStatementTransactionEntity withdrawal : transactions) {
            if (withdrawal.getId() == null || withdrawal.getTxDate() == null || withdrawal.getWithdrawals() == null
                    || withdrawal.getWithdrawals().signum() <= 0) continue;
            String description = withdrawal.getDescription() == null ? "" : withdrawal.getDescription().toLowerCase(java.util.Locale.ROOT);
            if (!looksLikeTransfer(description)) continue;
            for (BankStatementTransactionEntity deposit : transactions) {
                if (deposit.getId() == null || deposit.getId().equals(withdrawal.getId()) || deposit.getTxDate() == null
                        || deposit.getDeposits() == null || deposit.getDeposits().signum() <= 0) continue;
                if (withdrawal.getStatement() == null || deposit.getStatement() == null) continue;
                if (withdrawal.getStatement().getId().equals(deposit.getStatement().getId())) continue;
                if (withdrawal.getWithdrawals().compareTo(deposit.getDeposits()) == 0
                        && Math.abs(java.time.temporal.ChronoUnit.DAYS.between(withdrawal.getTxDate(), deposit.getTxDate())) <= 3) {
                    matched.add(withdrawal.getId()); matched.add(deposit.getId()); break;
                }
            }
        }
        return matched;
    }

    private boolean looksLikeTransfer(String description) {
        return description.contains("e-transfer") || description.contains("etransfer")
                || description.contains("interac transfer") || description.contains("transfer sent")
                || description.contains("transfer to") || description.contains("transfer from");
    }

    private boolean isNonActivityRow(String description) {
        return description.contains("closing balance") || description.contains("opening balance")
                || description.contains("balance forward") || description.contains("previous balance")
                || description.contains("new balance") || description.contains("statement balance");
    }

    private String classifyExpense(String description) {
        if (containsAny(description, "rent", "landlord", "property management")) return "RENT";
        if (containsAny(description, "grocery", "grocer", "freshco", "walmart", "costco", "no frills", "food basics", "metro", "sobeys")) return "GROCERIES";
        if (containsAny(description, "uber", "lyft", "esso", "shell", "petro", "gas station", "transit", "bus", "taxi")) return "TRANSPORTATION";
        if (containsAny(description, "phone", "mobile", "wireless", "rogers", "bell", "telus", "fido", "koodo", "freedom mobile")) return "PHONE";
        if (containsAny(description, "hydro", "electric", "water", "utility", "enbridge")) return "UTILITIES";
        if (containsAny(description, "internet", "wifi", "broadband")) return "INTERNET";
        if (containsAny(description, "netflix", "spotify", "subscription", "disney", "prime video")) return "SUBSCRIPTIONS";
        if (containsAny(description, "insurance")) return "INSURANCE";
        return "OTHER";
    }

    private boolean containsAny(String value, String... terms) {
        for (String term : terms) if (value.contains(term)) return true;
        return false;
    }

    private ScenarioSimulationResponse.Plan buildPlan(String id, String name, String explanation, int reduction,
            ScenarioSimulationRequest request, String currency, LocalDate start, LocalDate end,
            BigDecimal startingBalance, List<FundingSource> funding, List<RecurringExpense> fixedExpenses,
            List<UpcomingPayment> payments, java.util.Map<String, BigDecimal> variableMonthlyTargets) {
        List<Event> events = new ArrayList<>();
        for (FundingSource source : funding) {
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
        // Fixed commitments retain their actual due dates. Variable manual expenses are
        // represented by the category targets below, avoiding double counting.
        for (RecurringExpense expense : fixedExpenses) {
            if (!currency.equalsIgnoreCase(expense.getCurrency()) || expense.getAmount() == null || expense.getNextDueDate() == null) continue;
            LocalDate date = expense.getNextDueDate();
            while (!date.isAfter(end)) {
                if (!date.isBefore(start)) addEvent(events, date, end, expense.getAmount().negate(), "Fixed expense: " + expense.getExpenseName(), "EXPENSE");
                date = advance(date, expense.getFrequency().name());
            }
        }
        // Spread the monthly variable estimate as a dated mid-month cash outflow.
        for (var entry : variableMonthlyTargets.entrySet()) {
            BigDecimal amount = entry.getValue();
            if (amount == null || amount.signum() <= 0) continue;
            if (reduction > 0) amount = amount.multiply(BigDecimal.valueOf(100L - reduction))
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            LocalDate date = LocalDate.of(start.getYear(), start.getMonth(), Math.min(15, start.lengthOfMonth()));
            if (date.isBefore(start)) date = date.plusMonths(1);
            while (!date.isAfter(end)) {
                events.add(new Event(date, amount.negate(), entry.getKey().replace('_', ' ') + " estimated monthly spending", "EXPENSE", 1));
                date = date.plusMonths(1);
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
        BigDecimal monthlySavings = variableMonthlyTargets.values().stream().map(v -> v.multiply(BigDecimal.valueOf(reduction))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)).reduce(ZERO, BigDecimal::add).setScale(2, RoundingMode.HALF_UP);
        List<ScenarioSimulationResponse.VariableExpenseAdjustment> adjustments = new ArrayList<>();
        variableMonthlyTargets.forEach((category, current) -> {
            BigDecimal savings = current.multiply(BigDecimal.valueOf(reduction)).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            adjustments.add(new ScenarioSimulationResponse.VariableExpenseAdjustment(category, current,
                    current.subtract(savings).setScale(2, RoundingMode.HALF_UP), savings));
        });
        BigDecimal shortfall = request.protectedReserve().subtract(lowest).max(ZERO).setScale(2, RoundingMode.HALF_UP);
        boolean aboveReserve = lowest.compareTo(request.protectedReserve()) >= 0;
        boolean nonNegative = lowest.compareTo(ZERO) >= 0;
        List<String> insights = new ArrayList<>();
        if (nonNegative) insights.add("The projected accessible balance does not go below zero in this timeline.");
        else insights.add("The projection becomes negative. Additional confirmed funds or a revised payment plan may be needed.");
        if (aboveReserve) insights.add("The projected balance stays at or above the protected reserve.");
        else insights.add("The plan falls below the protected reserve by " + shortfall + " " + currency + ".");
        if (reduction > 0) insights.add("This comparison reduces the editable variable-spending assumptions by " + reduction + "%; fixed commitments remain unchanged.");
        if (timeline.isEmpty()) insights.add("No dated income or expense events were available in the projection window; verify missing dates in your financial profile.");
        return new ScenarioSimulationResponse.Plan(id, name, explanation, reduction, monthlySavings,
                dueDateBalance.setScale(2, RoundingMode.HALF_UP), lowest.setScale(2, RoundingMode.HALF_UP), lowestDate,
                balance.setScale(2, RoundingMode.HALF_UP), shortfall, aboveReserve, nonNegative, List.copyOf(insights),
                List.copyOf(adjustments), List.copyOf(timeline));
    }

    /** Converts a recurring expense amount into a monthly equivalent. */
    private BigDecimal monthlyEquivalent(BigDecimal amount, ExpenseFrequency frequency) {
        if (amount == null || frequency == null) return ZERO;
        BigDecimal monthly = switch (frequency) {
            case WEEKLY -> amount.multiply(BigDecimal.valueOf(52))
                    .divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            case BIWEEKLY -> amount.multiply(BigDecimal.valueOf(26))
                    .divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            case MONTHLY -> amount;
            case YEARLY -> amount.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
        };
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
