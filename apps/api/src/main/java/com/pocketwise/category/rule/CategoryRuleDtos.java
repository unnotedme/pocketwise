package com.pocketwise.category.rule;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class CategoryRuleDtos {

    private CategoryRuleDtos() {}

    /** {@code applyToExisting}: also categorize the user's uncategorized transactions that match. */
    public record CategoryRuleRequest(
            @NotBlank @Size(min = 2, max = 100) String matchText,
            @NotNull UUID categoryId,
            Boolean applyToExisting) {}

    public record CategoryRuleResponse(UUID id, String matchText, UUID categoryId, String categoryName,
            int appliedCount) {}

    public record ApplyResult(int updated) {}
}
