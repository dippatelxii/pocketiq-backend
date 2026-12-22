package com.pocketiq.service;

import com.pocketiq.dto.DetectedBill;
import com.pocketiq.dto.StatementTransaction;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.BillConfidence;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.pocketiq.service.StatementTestData.date;
import static com.pocketiq.service.StatementTestData.tx;
import static org.assertj.core.api.Assertions.assertThat;

/** Statements from January to April 2027, analysed on April 10, 2027. */
class RecurringBillDetectorTest {

    private static final LocalDate TODAY = date(4, 10);

    private final RecurringBillDetector detector = new RecurringBillDetector(new SpendingCategorizer());

    @Test
    void findsASteadyMonthlyBillAndPredictsTheNextCharge() {
        DetectedBill bill = single(detect(
                tx(1, date(1, 15), "NETFLIX.COM 866-579-7172", "-16.99"),
                tx(1, date(2, 15), "NETFLIX.COM 866-123-4567", "-16.99"),
                tx(1, date(3, 15), "NETFLIX.COM 866-579-7172", "-16.99")));

        assertThat(bill.name()).isEqualTo("Netflix Com");
        assertThat(bill.category()).isEqualTo(ExpenseCategory.SUBSCRIPTIONS);
        assertThat(bill.frequency()).isEqualTo(ExpenseFrequency.MONTHLY);
        assertThat(bill.expenseType()).isEqualTo(ExpenseType.FIXED);
        assertThat(bill.amount()).isEqualByComparingTo("16.99");
        assertThat(bill.monthlyAmount()).isEqualByComparingTo("16.99");
        assertThat(bill.occurrences()).isEqualTo(3);
        assertThat(bill.lastSeen()).isEqualTo(date(3, 15));
        assertThat(bill.nextExpected()).isEqualTo(date(4, 15));
        assertThat(bill.confidence()).isEqualTo(BillConfidence.HIGH);
        assertThat(bill.alreadyTrackedAs()).isNull();
    }

    @Test
    void usesTheLatestAmountForASteadyBill() {
        DetectedBill bill = single(detect(
                tx(1, date(1, 15), "SPOTIFY P1A2B3C4", "-16.49"),
                tx(1, date(2, 15), "SPOTIFY Q9Z8Y7X6", "-16.99"),
                tx(1, date(3, 15), "SPOTIFY R5T6U7V8", "-16.99")));

        assertThat(bill.name()).isEqualTo("Spotify");
        assertThat(bill.expenseType()).isEqualTo(ExpenseType.FIXED);
        assertThat(bill.amount()).isEqualByComparingTo("16.99");
    }

    @Test
    void findsABillWhoseAmountVariesAndAveragesIt() {
        // 80, 110, 95: more than 10% from the middle amount (95), but within 40%
        DetectedBill bill = single(detect(
                tx(1, date(1, 20), "TORONTO HYDRO", "-80.00"),
                tx(1, date(2, 19), "TORONTO HYDRO", "-110.00"),
                tx(1, date(3, 21), "TORONTO HYDRO", "-95.00")));

        assertThat(bill.category()).isEqualTo(ExpenseCategory.UTILITIES);
        assertThat(bill.expenseType()).isEqualTo(ExpenseType.VARIABLE);
        assertThat(bill.amount()).isEqualByComparingTo("95.00");
        assertThat(bill.confidence()).isEqualTo(BillConfidence.MEDIUM);
    }

    @Test
    void findsABiweeklyBillAndFlagsOneThatMayHaveStopped() {
        // Last charged February 12; by April 10 it has missed several fortnights
        DetectedBill bill = single(detect(
                tx(1, date(1, 1), "GOODLIFE FITNESS", "-24.99"),
                tx(1, date(1, 15), "GOODLIFE FITNESS", "-24.99"),
                tx(1, date(1, 29), "GOODLIFE FITNESS", "-24.99"),
                tx(1, date(2, 12), "GOODLIFE FITNESS", "-24.99")));

        assertThat(bill.frequency()).isEqualTo(ExpenseFrequency.BIWEEKLY);
        assertThat(bill.monthlyAmount()).isEqualByComparingTo("54.15");
        assertThat(bill.nextExpected()).isEqualTo(date(4, 23));
        assertThat(bill.confidence()).isEqualTo(BillConfidence.LOW);
    }

    @Test
    void findsRentPaidByETransferUnderThePersonPaid() {
        List<DetectedBill> bills = detect(
                tx(1, date(1, 1), "E-TRANSFER SENT JOHN SMITH ABC123", "-900.00"),
                tx(1, date(2, 1), "E-TRANSFER SENT JOHN SMITH QWE456", "-900.00"),
                tx(1, date(3, 1), "E-TRANSFER SENT JOHN SMITH ZXC789", "-900.00"),
                tx(1, date(4, 1), "E-TRANSFER SENT JOHN SMITH RTY012", "-900.00"),
                // A different person, paid once: not merged with the rent
                tx(1, date(2, 14), "E-TRANSFER SENT JANE DOE KLM345", "-40.00"));

        assertThat(single(bills).name()).isEqualTo("John Smith");
        assertThat(single(bills).nextExpected()).isEqualTo(date(5, 1));
    }

    @Test
    void ignoresIrregularOrUnsteadySpending() {
        assertThat(detect(
                // Coffee at irregular gaps
                tx(1, date(1, 3), "TIM HORTONS #123", "-2.50"),
                tx(1, date(1, 4), "TIM HORTONS #456", "-2.50"),
                tx(1, date(1, 20), "TIM HORTONS #123", "-2.50"),
                tx(1, date(2, 2), "TIM HORTONS #789", "-2.50"),
                // Weekly, but the amounts are far apart
                tx(1, date(1, 5), "NO FRILLS", "-20.00"),
                tx(1, date(1, 12), "NO FRILLS", "-90.00"),
                tx(1, date(1, 19), "NO FRILLS", "-45.00"),
                // Weekly needs three payments
                tx(1, date(3, 1), "PRESTO", "-10.00"),
                tx(1, date(3, 8), "PRESTO", "-10.00"),
                // Money in is never a bill
                tx(1, date(1, 15), "PAYROLL", "600.00"),
                tx(1, date(2, 15), "PAYROLL", "600.00"))).isEmpty();
    }

    @Test
    void countsTwoChargesOnTheSameDayAsOnePayment() {
        DetectedBill bill = single(detect(
                tx(1, date(1, 10), "SPOTIFY", "-5.99"),
                tx(1, date(1, 10), "SPOTIFY", "-5.99"),
                tx(1, date(2, 10), "SPOTIFY", "-11.98")));

        assertThat(bill.occurrences()).isEqualTo(2);
        assertThat(bill.amount()).isEqualByComparingTo("11.98");
        assertThat(bill.confidence()).isEqualTo(BillConfidence.MEDIUM);
    }

    @Test
    void marksBillsTheStudentAlreadyEntered() {
        List<DetectedBill> bills = detect(
                tx(1, date(1, 1), "E-TRANSFER SENT JOHN SMITH", "-900.00"),
                tx(1, date(2, 1), "E-TRANSFER SENT JOHN SMITH", "-900.00"),
                tx(1, date(1, 15), "NETFLIX.COM", "-16.99"),
                tx(1, date(2, 15), "NETFLIX.COM", "-16.99"),
                tx(1, date(1, 20), "ROGERS WIRELESS", "-45.00"),
                tx(1, date(2, 20), "ROGERS WIRELESS", "-45.00"));

        List<DetectedBill> marked = detector.markAlreadyTracked(bills, List.of(
                // Same category and amount
                expense("My streaming", ExpenseCategory.SUBSCRIPTIONS, "16.99", ExpenseFrequency.MONTHLY),
                // The e-Transfer's category is unknown, so the amount alone (within 5%) matches it
                expense("Rent", ExpenseCategory.RENT, "880.00", ExpenseFrequency.MONTHLY),
                // Same category, but $45 against $70 is too far apart
                expense("Phone plan", ExpenseCategory.PHONE, "70.00", ExpenseFrequency.MONTHLY)));

        assertThat(marked).extracting(DetectedBill::name, DetectedBill::alreadyTrackedAs).containsExactly(
                org.assertj.core.groups.Tuple.tuple("John Smith", "Rent"),
                org.assertj.core.groups.Tuple.tuple("Rogers Wireless", null),
                org.assertj.core.groups.Tuple.tuple("Netflix Com", "My streaming"));
    }

    @Test
    void matchesATypedExpenseByAShortenedName() {
        List<DetectedBill> bills = detect(
                tx(1, date(1, 15), "GOODLIFE FITNESS", "-60.00"),
                tx(1, date(2, 15), "GOODLIFE FITNESS", "-60.00"));

        // Typed in as OTHER and slightly cheaper, but the word "Goodlife" is shared
        List<DetectedBill> marked = detector.markAlreadyTracked(bills, List.of(
                expense("Goodlife gym", ExpenseCategory.OTHER, "55.00", ExpenseFrequency.MONTHLY)));

        assertThat(single(marked).alreadyTrackedAs()).isEqualTo("Goodlife gym");
    }

    private List<DetectedBill> detect(StatementTransaction... transactions) {
        return detector.detect(List.of(transactions), TODAY);
    }

    private static DetectedBill single(List<DetectedBill> bills) {
        assertThat(bills).hasSize(1);
        return bills.get(0);
    }

    private static RecurringExpense expense(String name, ExpenseCategory category, String amount, ExpenseFrequency frequency) {
        RecurringExpense expense = new RecurringExpense(null);
        expense.setExpenseName(name);
        expense.setCategory(category);
        expense.setAmount(new BigDecimal(amount));
        expense.setFrequency(frequency);
        expense.setExpenseType(ExpenseType.FIXED);
        expense.setCurrency("CAD");
        return expense;
    }
}
