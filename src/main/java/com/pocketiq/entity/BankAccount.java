package com.pocketiq.entity;

import com.pocketiq.enums.AccountType;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** An account whose balance the student types in. Never holds banking credentials or card details. */
@Entity
@Table(name = "bank_accounts", indexes = @Index(columnList = "student_profile_id"))
public class BankAccount extends AuditedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "student_profile_id", nullable = false, updatable = false)
    private StudentProfile studentProfile;

    @Column(nullable = false, length = 100)
    private String accountName;

    @Column(nullable = false, length = 100)
    private String institutionName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType accountType;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal currentBalance;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private LocalDateTime balanceUpdatedAt;

    protected BankAccount() {
    }

    public BankAccount(StudentProfile studentProfile) {
        this.studentProfile = studentProfile;
    }

    public StudentProfile getStudentProfile() { return studentProfile; }

    public String getAccountName() { return accountName; }
    public void setAccountName(String accountName) { this.accountName = accountName; }

    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }

    public AccountType getAccountType() { return accountType; }
    public void setAccountType(AccountType accountType) { this.accountType = accountType; }

    public BigDecimal getCurrentBalance() { return currentBalance; }

    /** Moves balanceUpdatedAt only when the balance really changes, not when the account is renamed. */
    public void setCurrentBalance(BigDecimal currentBalance) {
        if (this.currentBalance == null || this.currentBalance.compareTo(currentBalance) != 0) {
            this.currentBalance = currentBalance;
            this.balanceUpdatedAt = LocalDateTime.now();
        }
    }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public LocalDateTime getBalanceUpdatedAt() { return balanceUpdatedAt; }
}
