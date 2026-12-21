package com.pocketiq.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/** A major one-time or scheduled obligation, such as tuition. Regular bills are RecurringExpense. */
@Entity
@Table(name = "upcoming_payments", indexes = @Index(columnList = "student_profile_id"))
public class UpcomingPayment extends AuditedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_profile_id", nullable = false, updatable = false)
    private StudentProfile studentProfile;

    @Column(nullable = false, length = 100)
    private String paymentName;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate dueDate;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "is_paid", nullable = false)
    private boolean paid = false;

    @Column(length = 1000)
    private String notes;

    protected UpcomingPayment() {
    }

    public UpcomingPayment(StudentProfile studentProfile) {
        this.studentProfile = studentProfile;
    }

    public StudentProfile getStudentProfile() { return studentProfile; }

    public String getPaymentName() { return paymentName; }
    public void setPaymentName(String paymentName) { this.paymentName = paymentName; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public boolean isPaid() { return paid; }
    public void setPaid(boolean paid) { this.paid = paid; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
