package com.pocketiq.service;

import com.pocketiq.dto.ForecastItem;
import com.pocketiq.dto.Projection;
import com.pocketiq.dto.ScenarioChange;
import com.pocketiq.entity.FundingSource;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.entity.UpcomingPayment;
import com.pocketiq.enums.ChangeType;
import com.pocketiq.enums.ExpenseCategory;
import com.pocketiq.enums.ExpenseFrequency;
import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Works out a student's combined balance day by day. It has no database access and keeps no
 * state, so the same inputs always give the same projection: the baseline and the what-if run
 * through exactly the same steps, and only the scenario's changes differ between them.
 *
 * Amounts are taken as CAD; records in another currency are left out and explained in the notes.
 * On a day with both money in and money out, money out is applied first, so a projection never
 * hides a moment when the balance dips.
 */
@Component
public class CashFlowProjector {

    static final String CAD = "CAD";

    /** Enough for a weekly item over many years; stops a bad anchor date from looping forever. */
    private static final int MAX_OCCURRENCES = 1000;

    private static final Comparator<ForecastItem> BY_DATE_MONEY_OUT_FIRST = Comparator
            .comparing(ForecastItem::date)
            .thenComparing(item -> item.amount().signum());

    /** Saved funding, expenses and payments as dated items from {@code from} to {@code to}, both included. */
    public List<ForecastItem> baselineItems(
            List<FundingSource> fundingSources,
            List<RecurringExpense> expenses,
            List<UpcomingPayment> payments,
            LocalDate from,
            LocalDate to,
            List<String> notes) {

        List<ForecastItem> items = new ArrayList<>();

        for (FundingSource source : fundingSources) {
            String name = fundingName(source);
            if (!CAD.equals(source.getCurrency())) {
                notes.add(name + " was left out because it is not in CAD");
                continue;
            }
            if (source.getEstimatedAmount() == null || source.getNextExpectedDate() == null) {
                notes.add(name + " was left out because it has no amount or expected date");
                continue;
            }
            Period step = source.isRecurring() ? step(source.getFrequency()) : null;
            if (source.isRecurring() && step == null) {
                notes.add(name + " was counted once, on " + source.getNextExpectedDate()
                        + ", because it has no regular frequency");
            }
            addOccurrences(items, source.getNextExpectedDate(), step, null, from, to,
                    name, source.getEstimatedAmount(), null, false);
        }

        for (RecurringExpense expense : expenses) {
            String name = expense.getExpenseName();
            if (!CAD.equals(expense.getCurrency())) {
                notes.add(name + " was left out because it is not in CAD");
                continue;
            }
            LocalDate anchor = expense.getNextDueDate();
            if (anchor == null) {
                anchor = from;
                notes.add(name + " has no due date, so it is assumed to be due from " + from);
            }
            addOccurrences(items, anchor, step(expense.getFrequency()), null, from, to,
                    name, expense.getAmount().negate(), expense.getCategory(), false);
        }

        for (UpcomingPayment payment : payments) {
            String name = payment.getPaymentName();
            if (payment.isPaid() || payment.getDueDate().isAfter(to)) {
                continue;
            }
            if (!CAD.equals(payment.getCurrency())) {
                notes.add(name + " was left out because it is not in CAD");
                continue;
            }
            LocalDate date = payment.getDueDate();
            if (date.isBefore(from)) {
                notes.add(name + " was due on " + date + " and is not marked as paid, so it is counted on " + from);
                date = from;
            }
            items.add(ForecastItem.of(date, name, payment.getAmount().negate(), null, false));
        }

        return items;
    }

    /** The scenario's changes as dated items. Recurring changes repeat monthly from their start date. */
    public List<ForecastItem> changeItems(List<ScenarioChange> changes, LocalDate from, LocalDate to) {
        List<ForecastItem> items = new ArrayList<>();
        for (ScenarioChange change : changes) {
            BigDecimal signed = moneyOut(change.type()) ? change.amount().negate() : change.amount();
            Period step = change.type().isRecurring() ? Period.ofMonths(1) : null;
            addOccurrences(items, change.startDate(), step, change.endDate(), from, to,
                    change.description().trim(), signed, change.category(), true);
        }
        return items;
    }

    /** Applies the items in date order to the starting balance and records the balance after each one. */
    public Projection project(BigDecimal startingBalance, List<ForecastItem> items, LocalDate from, LocalDate to) {
        BigDecimal balance = startingBalance;
        BigDecimal lowest = startingBalance;
        LocalDate lowestDate = null;
        LocalDate runsOutOn = null;
        List<ForecastItem> applied = new ArrayList<>(items.size());

        for (ForecastItem item : items.stream().sorted(BY_DATE_MONEY_OUT_FIRST).toList()) {
            balance = balance.add(item.amount());
            applied.add(item.withBalanceAfter(balance));
            if (balance.compareTo(lowest) < 0) {
                lowest = balance;
                lowestDate = item.date();
            }
            if (runsOutOn == null && balance.signum() < 0) {
                runsOutOn = item.date();
            }
        }

        return new Projection(from, to, startingBalance, balance, lowest, lowestDate, runsOutOn, List.copyOf(applied));
    }

    /**
     * Adds an item on {@code anchor} and every {@code step} after it, keeping only the dates from
     * {@code from} to {@code to} (and up to {@code until}, if given). Each date is counted from the
     * anchor, so a monthly item on January 31 falls on February 28 and then March 31.
     */
    private void addOccurrences(List<ForecastItem> items, LocalDate anchor, Period step, LocalDate until,
                                LocalDate from, LocalDate to, String description, BigDecimal amount,
                                ExpenseCategory category, boolean fromScenario) {
        LocalDate last = until == null || until.isAfter(to) ? to : until;
        if (step == null) {
            if (!anchor.isBefore(from) && !anchor.isAfter(last)) {
                items.add(ForecastItem.of(anchor, description, amount, category, fromScenario));
            }
            return;
        }
        for (int n = 0; n < MAX_OCCURRENCES; n++) {
            LocalDate date = anchor.plus(step.multipliedBy(n));
            if (date.isAfter(last)) {
                return;
            }
            if (!date.isBefore(from)) {
                items.add(ForecastItem.of(date, description, amount, category, fromScenario));
            }
        }
    }

    private static boolean moneyOut(ChangeType type) {
        return type == ChangeType.ONE_OFF_COST || type == ChangeType.RECURRING_COST_CHANGE;
    }

    private static Period step(ExpenseFrequency frequency) {
        if (frequency == null) {
            return null;
        }
        return switch (frequency) {
            case WEEKLY -> Period.ofWeeks(1);
            case BIWEEKLY -> Period.ofWeeks(2);
            case MONTHLY -> Period.ofMonths(1);
            case YEARLY -> Period.ofYears(1);
        };
    }

    /** ONE_TIME, IRREGULAR or no frequency means there is no regular step. */
    private static Period step(FundingFrequency frequency) {
        if (frequency == null) {
            return null;
        }
        return switch (frequency) {
            case WEEKLY -> Period.ofWeeks(1);
            case BIWEEKLY -> Period.ofWeeks(2);
            case MONTHLY -> Period.ofMonths(1);
            case YEARLY -> Period.ofYears(1);
            case ONE_TIME, IRREGULAR -> null;
        };
    }

    private static String fundingName(FundingSource source) {
        String description = source.getDescription();
        if (description != null && !description.isBlank()) {
            return description.trim();
        }
        if (source.getSourceType() == FundingSourceType.GIC) {
            return "GIC";
        }
        String type = source.getSourceType().name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(type.charAt(0)) + type.substring(1);
    }
}
