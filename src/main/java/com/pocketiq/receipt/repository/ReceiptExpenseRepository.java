package com.pocketiq.receipt.repository;
import com.pocketiq.receipt.entity.ReceiptExpense;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface ReceiptExpenseRepository extends JpaRepository<ReceiptExpense,Long> {
 List<ReceiptExpense> findByUserIdOrderByReceiptDateDescIdDesc(Long userId);
 Optional<ReceiptExpense> findByUserIdAndFileHash(Long userId,String fileHash);
}
