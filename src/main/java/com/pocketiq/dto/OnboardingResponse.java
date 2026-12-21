package com.pocketiq.dto;

import java.util.List;

/** Everything the student has saved so far. The profile is null until it is first saved. */
public record OnboardingResponse(
        OnboardingStatusResponse status,
        StudentProfileResponse profile,
        List<FundingSourceResponse> fundingSources,
        List<BankAccountResponse> bankAccounts,
        List<RecurringExpenseResponse> recurringExpenses,
        List<UpcomingPaymentResponse> upcomingPayments
) {
}
