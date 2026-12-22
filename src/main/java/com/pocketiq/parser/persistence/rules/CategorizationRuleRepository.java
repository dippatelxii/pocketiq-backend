package com.pocketiq.parser.persistence.rules;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface CategorizationRuleRepository extends JpaRepository<CategorizationRuleEntity, Long> {
 List<CategorizationRuleEntity> findByUserIdOrderByCreatedAtDesc(String userId);
}
