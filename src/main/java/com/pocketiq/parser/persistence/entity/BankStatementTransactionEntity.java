package com.pocketiq.parser.persistence.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "bank_statement_transactions")
public class BankStatementTransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "statement_id", nullable = false)
    private BankStatementEntity statement;

    @Column(name = "user_id", nullable = false, length = 128)
    private String userId;

    @Column(name = "username", nullable = false, length = 150)
    private String username;

    @Column(name = "tx_date")
    private LocalDate txDate;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "withdrawals", precision = 19, scale = 2)
    private BigDecimal withdrawals;

    @Column(name = "deposits", precision = 19, scale = 2)
    private BigDecimal deposits;

    @Column(name = "balance", precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public BankStatementEntity getStatement() { return statement; }
    public LocalDate getTxDate() { return txDate; }
    public String getDescription() { return description; }
    public BigDecimal getWithdrawals() { return withdrawals; }
    public BigDecimal getDeposits() { return deposits; }
    public BigDecimal getBalance() { return balance; }

    public void setStatement(BankStatementEntity statement) { this.statement = statement; }
    public void setUserId(String userId) { this.userId = userId; }
    public void setUsername(String username) { this.username = username; }
    public void setTxDate(LocalDate txDate) { this.txDate = txDate; }
    public void setDescription(String description) { this.description = description; }
    public void setWithdrawals(BigDecimal withdrawals) { this.withdrawals = withdrawals; }
    public void setDeposits(BigDecimal deposits) { this.deposits = deposits; }
    public void setBalance(BigDecimal balance) { this.balance = balance; }

    @Override
    public String toString() {
        return "BankStatementTransactionEntity[REDACTED]";
    }
}