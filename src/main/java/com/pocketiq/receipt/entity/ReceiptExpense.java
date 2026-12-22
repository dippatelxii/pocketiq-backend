package com.pocketiq.receipt.entity;

import com.pocketiq.entity.User;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "receipt_expenses", indexes = {
    @Index(name = "idx_receipt_user_date", columnList = "user_id, receipt_date"),
    @Index(name = "idx_receipt_hash", columnList = "user_id, file_hash", unique = true)
})
public class ReceiptExpense {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "user_id", nullable = false) private User user;
    @Column(nullable = false, length = 160) private String merchant;
    @Column(name = "receipt_date", nullable = false) private LocalDate receiptDate;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal subtotal;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal tax;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal total;
    @Column(nullable = false, length = 60) private String category;
    @Column(nullable = false, length = 3) private String currency = "CAD";
    @Column(name = "file_hash", nullable = false, length = 64) private String fileHash;
    @Column(name = "stored_file_name", length = 255) private String storedFileName;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "receipt_expense_items", joinColumns = @JoinColumn(name = "receipt_expense_id"))
    private List<ReceiptItem> items = new ArrayList<>();
    protected ReceiptExpense() {}
    public ReceiptExpense(User user) { this.user = user; }
    @PrePersist void created() { createdAt = LocalDateTime.now(); }
    public Long getId(){return id;} public User getUser(){return user;} public String getMerchant(){return merchant;} public void setMerchant(String v){merchant=v;}
    public LocalDate getReceiptDate(){return receiptDate;} public void setReceiptDate(LocalDate v){receiptDate=v;}
    public BigDecimal getSubtotal(){return subtotal;} public void setSubtotal(BigDecimal v){subtotal=v;} public BigDecimal getTax(){return tax;} public void setTax(BigDecimal v){tax=v;}
    public BigDecimal getTotal(){return total;} public void setTotal(BigDecimal v){total=v;} public String getCategory(){return category;} public void setCategory(String v){category=v;}
    public String getCurrency(){return currency;} public void setCurrency(String v){currency=v;} public String getFileHash(){return fileHash;} public void setFileHash(String v){fileHash=v;}
    public String getStoredFileName(){return storedFileName;} public void setStoredFileName(String v){storedFileName=v;} public LocalDateTime getCreatedAt(){return createdAt;}
    public List<ReceiptItem> getItems(){return items;} public void setItems(List<ReceiptItem> v){items=v;}
}
