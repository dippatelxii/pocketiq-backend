
package com.pocketiq.service;

import com.pocketiq.dto.DashboardResponse;
import com.pocketiq.entity.*;
import com.pocketiq.repository.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class DashboardService {

    private final CurrentUserService currentUser;
    private final StudentProfileRepository profiles;
    private final BankAccountRepository accounts;
    private final FundingSourceRepository funding;
    private final RecurringExpenseRepository expenses;
    private final UpcomingPaymentRepository payments;

    public DashboardService(
            CurrentUserService currentUser,
            StudentProfileRepository profiles,
            BankAccountRepository accounts,
            FundingSourceRepository funding,
            RecurringExpenseRepository expenses,
            UpcomingPaymentRepository payments
    ) {
        this.currentUser = currentUser;
        this.profiles = profiles;
        this.accounts = accounts;
        this.funding = funding;
        this.expenses = expenses;
        this.payments = payments;
    }

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard() {

        Long userId = currentUser.getCurrentUserId();

        StudentProfile profile = profiles.findByUserId(userId)
                .orElseThrow(() ->
                        new IllegalStateException("Student profile not found"));

        List<BankAccount> accountRows =
                accounts.findByStudentProfileUserIdOrderByIdAsc(userId);

        List<FundingSource> fundingRows =
                funding.findByStudentProfileUserIdOrderByIdAsc(userId);

        List<RecurringExpense> expenseRows =
                expenses.findByStudentProfileUserIdOrderByIdAsc(userId);

        List<UpcomingPayment> paymentRows =
                payments.findByStudentProfileUserIdOrderByIdAsc(userId);

        // Bank accounts
        var accountItems = accountRows.stream()
                .map(a -> new DashboardResponse.AccountItem(
                        a.getId(),
                        a.getAccountName(),
                        a.getInstitutionName(),
                        a.getAccountType().name(),
                        a.getCurrentBalance(),
                        a.getCurrency(),
                        a.getBalanceUpdatedAt() == null
                                ? null
                                : a.getBalanceUpdatedAt().toLocalDate()
                ))
                .toList();

        // Funding sources
        var fundingItems = fundingRows.stream()
                .map(f -> new DashboardResponse.FundingItem(
                        f.getId(),
                        Optional.ofNullable(f.getDescription())
                                .filter(s -> !s.isBlank())
                                .orElse(f.getSourceType().name()),
                        f.getSourceType().name(),
                        f.getEstimatedAmount(),
                        f.getCurrency(),
                        f.getFrequency() == null
                                ? null
                                : f.getFrequency().name(),
                        f.isRecurring(),
                        f.getNextExpectedDate()
                ))
                .toList();

        // Recurring expenses
        var expenseItems = expenseRows.stream()
                .map(e -> new DashboardResponse.ExpenseItem(
                        e.getId(),
                        e.getExpenseName(),
                        e.getCategory().name(),
                        e.getAmount(),
                        e.getCurrency(),
                        e.getFrequency().name(),
                        e.getExpenseType().name(),
                        e.getNextDueDate()
                ))
                .toList();

        // Upcoming unpaid payments
        var paymentItems = paymentRows.stream()
                .map(p -> new DashboardResponse.PaymentItem(
                        p.getId(),
                        p.getPaymentName(),
                        p.getAmount(),
                        p.getCurrency(),
                        p.getDueDate(),
                        p.isPaid()
                ))
                .filter(p -> !p.paid())
                .sorted(Comparator.comparing(
                        DashboardResponse.PaymentItem::dueDate,
                        Comparator.nullsLast(Comparator.naturalOrder())
                ))
                .toList();

        return new DashboardResponse(

                new DashboardResponse.StudentSummary(
                        profile.getUser().getFirstName(),
                        profile.getUser().getLastName(),
                        profile.getInstitutionName(),
                        profile.getProgramName(),
                        profile.getPrimaryFinancialGoal(),
                        profile.getReviewFrequency() == null
                                ? null
                                : profile.getReviewFrequency().name()
                ),

                accountItems,

                totals(accountRows.stream()
                        .map(a -> Map.entry(
                                a.getCurrency(),
                                a.getCurrentBalance()
                        ))
                        .toList()),

                fundingItems,
                expenseItems,
                paymentItems,

                totals(expenseRows.stream()
                        .map(e -> Map.entry(
                                e.getCurrency(),
                                monthly(
                                        e.getAmount(),
                                        e.getFrequency().name()
                                )
                        ))
                        .toList()),

                totals(fundingRows.stream()
                        .filter(FundingSource::isRecurring)
                        .filter(f -> f.getEstimatedAmount() != null
                                && f.getFrequency() != null)
                        .map(f -> Map.entry(
                                f.getCurrency(),
                                monthly(
                                        f.getEstimatedAmount(),
                                        f.getFrequency().name()
                                )
                        ))
                        .toList())
        );
    }

    // Convert recurring amounts into monthly equivalents
    private BigDecimal monthly(
            BigDecimal amount,
            String frequency
    ) {
    	BigDecimal factor = switch (frequency) {
        case "WEEKLY" ->
                BigDecimal.valueOf(52)
                        .divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);

        case "BIWEEKLY" ->
                BigDecimal.valueOf(26)
                        .divide(BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP);

        case "YEARLY" ->
                BigDecimal.ONE.divide(
                        BigDecimal.valueOf(12), 8, RoundingMode.HALF_UP
                );

        case "MONTHLY" -> BigDecimal.ONE;

        case "ONE_TIME", "IRREGULAR" -> BigDecimal.ZERO;

        default -> BigDecimal.ZERO;
    };

        return amount.multiply(factor)
                .setScale(2, RoundingMode.HALF_UP);
    }

    // Group totals by currency
    private List<DashboardResponse.CurrencyTotal> totals(
            List<Map.Entry<String, BigDecimal>> values
    ) {
        Map<String, BigDecimal> grouped = values.stream()
                .filter(e -> e.getValue() != null)
                .collect(Collectors.groupingBy(
                        Map.Entry::getKey,
                        TreeMap::new,
                        Collectors.reducing(
                                BigDecimal.ZERO,
                                Map.Entry::getValue,
                                BigDecimal::add
                        )
                ));

        return grouped.entrySet().stream()
                .map(e -> new DashboardResponse.CurrencyTotal(
                        e.getKey(),
                        e.getValue().setScale(
                                2,
                                RoundingMode.HALF_UP
                        )
                ))
                .toList();
    }
}
