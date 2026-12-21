package com.pocketiq.enums;

/**
 * The kinds of "what if" change a student can describe. Recurring changes repeat monthly from their
 * start date until their end date, or until the end of the projection.
 */
public enum ChangeType {
    /** Money out once, such as a fee increase due on a given day. */
    ONE_OFF_COST,
    /** A monthly cost goes up (positive amount) or down (negative amount), such as a rent increase. */
    RECURRING_COST_CHANGE,
    /** Monthly income goes up (positive amount) or down (negative amount), such as fewer work hours. */
    INCOME_CHANGE,
    /** Money in once, such as a GIC instalment or a scholarship payment. */
    FUNDS_RELEASED;

    public boolean isRecurring() {
        return this == RECURRING_COST_CHANGE || this == INCOME_CHANGE;
    }
}
