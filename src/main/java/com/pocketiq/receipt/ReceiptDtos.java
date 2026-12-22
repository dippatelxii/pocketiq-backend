package com.pocketiq.receipt;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
public final class ReceiptDtos {
 private ReceiptDtos() {}
 public record ItemPreview(String description,int quantity,BigDecimal unitPrice,BigDecimal lineTotal,String category) {}
 public record ScanPreview(String merchant,LocalDate receiptDate,BigDecimal subtotal,BigDecimal tax,BigDecimal total,String category,String currency,String fileHash,boolean duplicate,List<ItemPreview> items,List<String> warnings) {}
 public record ConfirmRequest(String merchant,LocalDate receiptDate,BigDecimal subtotal,BigDecimal tax,BigDecimal total,String category,String currency,String fileHash,List<ItemPreview> items) {}
 public record SavedReceipt(Long id,String merchant,LocalDate receiptDate,BigDecimal subtotal,BigDecimal tax,BigDecimal total,String category,String currency,List<ItemPreview> items) {}
}
