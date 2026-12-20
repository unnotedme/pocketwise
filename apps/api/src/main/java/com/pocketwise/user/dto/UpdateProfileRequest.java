package com.pocketwise.user.dto;

import com.pocketwise.user.entity.BudgetingMode;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partial update: null fields are left unchanged. */
public record UpdateProfileRequest(
        @Size(min = 1, max = 100, message = "must be between 1 and 100 characters") String displayName,
        @Pattern(regexp = "^[A-Z]{3}$", message = "must be a 3-letter ISO currency code") String defaultCurrency,
        @Size(max = 64) String timezone,
        @Pattern(regexp = "^[a-z]{2}(-[A-Z]{2})?$", message = "must look like en-CA") String locale,
        BudgetingMode budgetingMode) {}
