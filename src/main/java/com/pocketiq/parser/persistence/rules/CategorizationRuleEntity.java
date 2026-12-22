package com.pocketiq.parser.persistence.rules;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "transaction_categorization_rules", indexes = @Index(name = "idx_category_rule_user", columnList = "user_id"))
public class CategorizationRuleEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="user_id", nullable=false, length=128) private String userId;
    @Column(name="keyword", nullable=false, length=120) private String keyword;
    @Column(name="category", nullable=false, length=40) private String category;
    @Column(name="apply_existing", nullable=false) private boolean applyExisting;
    @Column(name="created_at", nullable=false) private Instant createdAt = Instant.now();
    public Long getId(){return id;} public String getUserId(){return userId;} public String getKeyword(){return keyword;} public String getCategory(){return category;} public boolean isApplyExisting(){return applyExisting;}
    public void setUserId(String v){userId=v;} public void setKeyword(String v){keyword=v;} public void setCategory(String v){category=v;} public void setApplyExisting(boolean v){applyExisting=v;}
}
