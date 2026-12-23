package com.pocketwise.category.rule;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Locale;
import java.util.UUID;

/** "Descriptions containing {@code matchText} go in {@code categoryId}." Match text is stored lowercase. */
@Entity
@Table(name = "category_rules")
public class CategoryRule extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(name = "match_text", nullable = false, length = 100)
    private String matchText;

    @Column(name = "category_id", nullable = false)
    private UUID categoryId;

    protected CategoryRule() {}

    public CategoryRule(UUID ownerUserId, String matchText, UUID categoryId) {
        this.ownerUserId = ownerUserId;
        update(matchText, categoryId);
    }

    public void update(String matchText, UUID categoryId) {
        this.matchText = normalize(matchText);
        this.categoryId = categoryId;
    }

    /** Lowercase, trimmed, inner whitespace collapsed: how both rules and descriptions are compared. */
    public static String normalize(String text) {
        return text == null ? "" : text.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    public boolean matches(String description) {
        return normalize(description).contains(matchText);
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getMatchText() {
        return matchText;
    }

    public UUID getCategoryId() {
        return categoryId;
    }
}
