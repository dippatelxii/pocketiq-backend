package com.pocketiq.entity;

import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.enums.FundingSourceType;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Money a student receives or has access to. This is not monthly income: a GIC, a loan or a
 * one-time transfer may only have an amount and the date it becomes available.
 */
@Entity
@Table(name = "funding_sources", indexes = @Index(columnList = "student_profile_id"))
public class FundingSource extends AuditedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_profile_id", nullable = false, updatable = false)
    private StudentProfile studentProfile;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private FundingSourceType sourceType;

    @Column(length = 255)
    private String description;

    @Column(precision = 12, scale = 2)
    private BigDecimal estimatedAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private FundingFrequency frequency;

    private LocalDate nextExpectedDate;

    @Column(name = "is_recurring", nullable = false)
    private boolean recurring;

    @Column(length = 1000)
    private String notes;

    protected FundingSource() {
    }

    public FundingSource(StudentProfile studentProfile) {
        this.studentProfile = studentProfile;
    }

    public StudentProfile getStudentProfile() { return studentProfile; }

    public FundingSourceType getSourceType() { return sourceType; }
    public void setSourceType(FundingSourceType sourceType) { this.sourceType = sourceType; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getEstimatedAmount() { return estimatedAmount; }
    public void setEstimatedAmount(BigDecimal estimatedAmount) { this.estimatedAmount = estimatedAmount; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public FundingFrequency getFrequency() { return frequency; }
    public void setFrequency(FundingFrequency frequency) { this.frequency = frequency; }

    public LocalDate getNextExpectedDate() { return nextExpectedDate; }
    public void setNextExpectedDate(LocalDate nextExpectedDate) { this.nextExpectedDate = nextExpectedDate; }

    public boolean isRecurring() { return recurring; }
    public void setRecurring(boolean recurring) { this.recurring = recurring; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
