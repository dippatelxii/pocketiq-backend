package com.pocketiq.parser.persistence.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "bank_statements", uniqueConstraints = @UniqueConstraint(name = "uk_bank_statement_user_hash", columnNames = {"user_id", "file_hash"}))
public class BankStatementEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 128)
    private String userId;

    @Column(name = "username", nullable = false, length = 150)
    private String username;

    @Column(name = "bank_code", nullable = false, length = 32)
    private String bankCode;

    @Column(name = "file_hash", length = 64)
    private String fileHash;

    @Column(name = "opening_balance", precision = 19, scale = 2)
    private BigDecimal openingBalance;

    @Column(name = "total_deposits", precision = 19, scale = 2)
    private BigDecimal totalDeposits;

    @Column(name = "total_withdrawals", precision = 19, scale = 2)
    private BigDecimal totalWithdrawals;

    @Column(name = "closing_balance", precision = 19, scale = 2)
    private BigDecimal closingBalance;

    @Column(name = "parse_status", nullable = false, length = 24)
    private String parseStatus;

    @Column(name = "skipped_steps", length = 500)
    private String skippedSteps;

    @Column(name = "skipped_activity_rows", nullable = false)
    private int skippedActivityRows;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
    public String getUserId() { return userId; }
    public String getUsername() { return username; }
    public String getBankCode() { return bankCode; }
    public String getFileHash() { return fileHash; }
    public BigDecimal getOpeningBalance() { return openingBalance; }
    public BigDecimal getTotalDeposits() { return totalDeposits; }
    public BigDecimal getTotalWithdrawals() { return totalWithdrawals; }
    public BigDecimal getClosingBalance() { return closingBalance; }
    public String getParseStatus() { return parseStatus; }
    public String getSkippedSteps() { return skippedSteps; }
    public int getSkippedActivityRows() { return skippedActivityRows; }
    public Instant getCreatedAt() { return createdAt; }
    public void setFileHash(String fileHash) { this.fileHash = fileHash; }
    public void setUserId(String userId) { this.userId = userId; }
    public void setUsername(String username) { this.username = username; }
    public void setBankCode(String bankCode) { this.bankCode = bankCode; }
    public void setOpeningBalance(BigDecimal openingBalance) { this.openingBalance = openingBalance; }
    public void setTotalDeposits(BigDecimal totalDeposits) { this.totalDeposits = totalDeposits; }
    public void setTotalWithdrawals(BigDecimal totalWithdrawals) { this.totalWithdrawals = totalWithdrawals; }
    public void setClosingBalance(BigDecimal closingBalance) { this.closingBalance = closingBalance; }
    public void setParseStatus(String parseStatus) { this.parseStatus = parseStatus; }
    public void setSkippedSteps(String skippedSteps) { this.skippedSteps = skippedSteps; }
    public void setSkippedActivityRows(int skippedActivityRows) { this.skippedActivityRows = skippedActivityRows; }

    @Override
    public String toString() {
        return "BankStatementEntity[id=" + id + ", bank=" + bankCode + ", status=" + parseStatus + "]";
    }
}