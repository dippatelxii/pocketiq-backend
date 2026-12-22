package com.pocketiq.service;

import com.pocketiq.dto.DetectedBill;
import com.pocketiq.dto.StatementTransaction;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.enums.BillConfidence;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.ExpenseType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Finds bills in statement withdrawals: payments to the same merchant at a regular interval for a
 * similar amount. It has no database access, so every rule can be tested with hand-made data.
 *
 * - Merchant: the description without card-payment prefixes, store numbers and reference codes,
 *   so "NETFLIX.COM 866-579" and "NETFLIX.COM 866-123" are the same merchant. For an Interac
 *   e-Transfer the merchant is the person paid, so rent paid by e-Transfer is found too.
 * - Interval: every gap between payments must fit one frequency: 5-9 days is weekly, 12-16
 *   biweekly, 26-35 monthly and 350-380 yearly. Weekly and biweekly need 3 payments, the others 2.
 * - Amount: within 10% (or $2) of the middle amount is a steady FIXED bill; within 40% is a
 *   VARIABLE one such as hydro. Anything less regular is ordinary shopping, not a bill.
 */
@Component
public class RecurringBillDetector {

    private static final BigDecimal FIXED_TOLERANCE = new BigDecimal("0.10");
    private static final BigDecimal FIXED_TOLERANCE_DOLLARS = new BigDecimal("2.00");
    private static final BigDecimal VARIABLE_TOLERANCE = new BigDecimal("0.40");
    /** Typed-in and detected amounts this close (per month) can be the same bill. */
    private static final BigDecimal MATCH_TOLERANCE = new BigDecimal("0.15");
    /** A bill of unknown category (often rent paid by e-Transfer) matches on amount alone, if this close. */
    private static final BigDecimal AMOUNT_ONLY_TOLERANCE = new BigDecimal("0.05");
    private static final int MERCHANT_WORDS = 3;

    private static final Pattern PAYMENT_PREFIX = Pattern.compile(
            "^(?:POS PURCHASE|POINT OF SALE PURCHASE|VISA DEBIT (?:RETAIL )?PURCHASE|DEBIT (?:CARD )?PURCHASE"
                    + "|CONTACTLESS INTERAC (?:RETAIL )?PURCHASE|INTERAC (?:RETAIL )?PURCHASE"
                    + "|PRE ?AUTH(?:ORIZED)? (?:DEBIT|PAYMENT)|BILL PAYMENT|MISC PAYMENT|RECURRING PAYMENT"
                    + "|PAD|PURCHASE)\\s+");

    private static final Set<String> E_TRANSFER_WORDS = Set.of(
            "E", "TRANSFER", "ETRANSFER", "TFR", "ETFR", "INTERAC", "SENT", "SEND", "TO", "MONEY", "VIREMENT", "ENVOYE");

    private record Band(ExpenseFrequency frequency, int minDays, int maxDays, int minPayments, Period step) {
    }

    private static final List<Band> BANDS = List.of(
            new Band(ExpenseFrequency.WEEKLY, 5, 9, 3, Period.ofWeeks(1)),
            new Band(ExpenseFrequency.BIWEEKLY, 12, 16, 3, Period.ofWeeks(2)),
            new Band(ExpenseFrequency.MONTHLY, 26, 35, 2, Period.ofMonths(1)),
            new Band(ExpenseFrequency.YEARLY, 350, 380, 2, Period.ofYears(1)));

    private final SpendingCategorizer categorizer;

    public RecurringBillDetector(SpendingCategorizer categorizer) {
        this.categorizer = categorizer;
    }

    /** Bills in the given transactions, most expensive per month first. today is used to predict the next date. */
    public List<DetectedBill> detect(List<StatementTransaction> transactions, LocalDate today) {
        Map<String, List<StatementTransaction>> byMerchant = new LinkedHashMap<>();
        for (StatementTransaction tx : transactions) {
            String merchant = merchantKey(tx.description());
            if (tx.isWithdrawal() && !merchant.isEmpty()) {
                byMerchant.computeIfAbsent(merchant, k -> new ArrayList<>()).add(tx);
            }
        }

        List<DetectedBill> bills = new ArrayList<>();
        for (Map.Entry<String, List<StatementTransaction>> merchant : byMerchant.entrySet()) {
            DetectedBill bill = asBill(merchant.getKey(), merchant.getValue(), today);
            if (bill != null) {
                bills.add(bill);
            }
        }
        bills.sort(Comparator.comparing(DetectedBill::monthlyAmount).reversed().thenComparing(DetectedBill::name));
        return List.copyOf(bills);
    }

    /**
     * Marks each bill the student already typed in, so it is not counted twice. A typed expense
     * matches a bill when they cost about the same per month (within 15%) and either share a
     * category other than OTHER or share a word of 4 or more letters in their names. A bill whose
     * category is unknown, such as rent paid by e-Transfer to a person, matches on amount alone
     * when it is within 5%.
     * Each typed expense matches at most one bill: the closest in amount.
     */
    public List<DetectedBill> markAlreadyTracked(List<DetectedBill> bills, List<RecurringExpense> expenses) {
        List<DetectedBill> result = new ArrayList<>(bills);
        Set<Integer> matched = new HashSet<>();
        for (RecurringExpense expense : expenses) {
            if (expense.getAmount() == null || expense.getFrequency() == null) {
                continue;
            }
            BigDecimal expenseMonthly = monthly(expense.getAmount(), expense.getFrequency());
            int best = -1;
            BigDecimal bestGap = null;
            for (int i = 0; i < result.size(); i++) {
                DetectedBill bill = result.get(i);
                if (matched.contains(i) || !sameBill(expense, expenseMonthly, bill)) {
                    continue;
                }
                BigDecimal gap = bill.monthlyAmount().subtract(expenseMonthly).abs();
                if (bestGap == null || gap.compareTo(bestGap) < 0) {
                    best = i;
                    bestGap = gap;
                }
            }
            if (best >= 0) {
                matched.add(best);
                result.set(best, result.get(best).trackedAs(expense.getExpenseName()));
            }
        }
        return List.copyOf(result);
    }

    private DetectedBill asBill(String merchant, List<StatementTransaction> payments, LocalDate today) {
        // Two charges on the same day count as one payment of their total
        TreeMap<LocalDate, BigDecimal> byDate = new TreeMap<>();
        for (StatementTransaction tx : payments) {
            byDate.merge(tx.date(), tx.amount().negate(), BigDecimal::add);
        }
        List<LocalDate> dates = new ArrayList<>(byDate.keySet());
        List<BigDecimal> amounts = new ArrayList<>(byDate.values());
        if (dates.size() < 2) {
            return null;
        }

        Band band = bandFor(dates);
        if (band == null || dates.size() < band.minPayments()) {
            return null;
        }

        BigDecimal middle = median(amounts);
        BigDecimal largestGap = amounts.stream().map(a -> a.subtract(middle).abs()).max(Comparator.naturalOrder()).orElseThrow();
        ExpenseType type;
        if (largestGap.compareTo(FIXED_TOLERANCE_DOLLARS) <= 0 || largestGap.compareTo(middle.multiply(FIXED_TOLERANCE)) <= 0) {
            type = ExpenseType.FIXED;
        } else if (largestGap.compareTo(middle.multiply(VARIABLE_TOLERANCE)) <= 0) {
            type = ExpenseType.VARIABLE;
        } else {
            return null;
        }

        BigDecimal amount = type == ExpenseType.FIXED
                ? amounts.get(amounts.size() - 1)
                : amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(amounts.size()), 2, RoundingMode.HALF_UP);
        amount = amount.setScale(2, RoundingMode.HALF_UP);

        LocalDate lastSeen = dates.get(dates.size() - 1);
        int periodsAhead = 1;
        while (lastSeen.plus(band.step().multipliedBy(periodsAhead)).isBefore(today)) {
            periodsAhead++;
        }
        LocalDate nextExpected = lastSeen.plus(band.step().multipliedBy(periodsAhead));

        BillConfidence confidence;
        if (periodsAhead > 2) {
            confidence = BillConfidence.LOW;
        } else if (dates.size() >= 3 && type == ExpenseType.FIXED) {
            confidence = BillConfidence.HIGH;
        } else {
            confidence = BillConfidence.MEDIUM;
        }

        String latestDescription = payments.get(payments.size() - 1).description();
        return new DetectedBill(
                displayName(merchant),
                categorizer.categorize(latestDescription),
                band.frequency(),
                type,
                amount,
                monthly(amount, band.frequency()).setScale(2, RoundingMode.HALF_UP),
                dates.size(),
                lastSeen,
                nextExpected,
                confidence,
                null);
    }

    /** The frequency every gap between payments fits, or null if the gaps are irregular. */
    private static Band bandFor(List<LocalDate> dates) {
        for (Band band : BANDS) {
            boolean fits = true;
            for (int i = 1; i < dates.size() && fits; i++) {
                long days = ChronoUnit.DAYS.between(dates.get(i - 1), dates.get(i));
                fits = days >= band.minDays() && days <= band.maxDays();
            }
            if (fits) {
                return band;
            }
        }
        return null;
    }

    /**
     * The merchant part of a description, upper case: card prefixes, words containing digits (store
     * numbers, reference codes, phone numbers) and anything past the first 3 words (city, province)
     * are dropped. For an e-Transfer the transfer words are dropped, leaving the person paid.
     */
    static String merchantKey(String description) {
        String text = SpendingCategorizer.normalize(description);
        text = PAYMENT_PREFIX.matcher(text).replaceFirst("");
        boolean eTransfer = TransactionCleaner.isETransfer(description);
        return Arrays.stream(text.split(" "))
                .filter(word -> !word.isEmpty() && word.chars().noneMatch(Character::isDigit))
                .filter(word -> !eTransfer || !E_TRANSFER_WORDS.contains(word))
                .limit(MERCHANT_WORDS)
                .collect(Collectors.joining(" "));
    }

    private boolean sameBill(RecurringExpense expense, BigDecimal expenseMonthly, DetectedBill bill) {
        BigDecimal larger = bill.monthlyAmount().max(expenseMonthly);
        BigDecimal gap = bill.monthlyAmount().subtract(expenseMonthly).abs();
        if (gap.compareTo(larger.multiply(MATCH_TOLERANCE)) > 0) {
            return false;
        }
        if (bill.category() == ExpenseCategory.OTHER && gap.compareTo(larger.multiply(AMOUNT_ONLY_TOLERANCE)) <= 0) {
            return true;
        }
        boolean sameCategory = expense.getCategory() != null && expense.getCategory() != ExpenseCategory.OTHER
                && expense.getCategory() == bill.category();
        return sameCategory || shareAWord(expense.getExpenseName(), bill.name());
    }

    private static boolean shareAWord(String a, String b) {
        Set<String> words = Arrays.stream(SpendingCategorizer.normalize(a).split(" "))
                .filter(word -> word.length() >= 4).collect(Collectors.toSet());
        return Arrays.stream(SpendingCategorizer.normalize(b).split(" ")).anyMatch(words::contains);
    }

    /** The amount in an average month: 52 weeks or 26 fortnights spread over 12 months. */
    static BigDecimal monthly(BigDecimal amount, ExpenseFrequency frequency) {
        BigDecimal twelve = BigDecimal.valueOf(12);
        return switch (frequency) {
            case WEEKLY -> amount.multiply(BigDecimal.valueOf(52)).divide(twelve, 10, RoundingMode.HALF_UP);
            case BIWEEKLY -> amount.multiply(BigDecimal.valueOf(26)).divide(twelve, 10, RoundingMode.HALF_UP);
            case MONTHLY -> amount;
            case YEARLY -> amount.divide(twelve, 10, RoundingMode.HALF_UP);
        };
    }

    private static BigDecimal median(List<BigDecimal> amounts) {
        List<BigDecimal> sorted = amounts.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1
                ? sorted.get(n / 2)
                : sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
    }

    private static String displayName(String merchant) {
        return Arrays.stream(merchant.toLowerCase(Locale.CANADA).split(" "))
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }
}
