package com.pocketwise.category.rule;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CategoryRuleRepository extends JpaRepository<CategoryRule, UUID> {

    List<CategoryRule> findByOwnerUserIdOrderByMatchTextAsc(UUID ownerUserId);

    Optional<CategoryRule> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    Optional<CategoryRule> findByOwnerUserIdAndMatchText(UUID ownerUserId, String matchText);
}
