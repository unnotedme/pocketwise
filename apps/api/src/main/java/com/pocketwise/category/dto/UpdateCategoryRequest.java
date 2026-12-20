package com.pocketwise.category.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Partial update; null fields are left unchanged. */
public record UpdateCategoryRequest(
        @Size(min = 1, max = 60) String name,
        @Pattern(regexp = CategoryRules.ICON) String icon,
        @Pattern(regexp = CategoryRules.COLOR) String color,
        Boolean archived) {}
