package com.pocketiq.receipt.entity;
import jakarta.persistence.*;
import java.math.BigDecimal;
@Embeddable
public class ReceiptItem {
    @Column(name="description", nullable=false, length=220) private String description;
    @Column(name="quantity", nullable=false) private int quantity = 1;
    @Column(name="unit_price", precision=12, scale=2) private BigDecimal unitPrice;
    @Column(name="line_total", nullable=false, precision=12, scale=2) private BigDecimal lineTotal;
    @Column(name="item_category", nullable=false, length=60) private String category;
    protected ReceiptItem() {}
    public ReceiptItem(String d,int q,BigDecimal u,BigDecimal t,String c){description=d;quantity=q;unitPrice=u;lineTotal=t;category=c;}
    public String getDescription(){return description;} public int getQuantity(){return quantity;} public BigDecimal getUnitPrice(){return unitPrice;} public BigDecimal getLineTotal(){return lineTotal;} public String getCategory(){return category;}
}
