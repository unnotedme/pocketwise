package com.pocketwise.category.dto;

import com.pocketwise.category.entity.CategoryKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateCategoryRequest(
        @NotBlank @Size(max = 60) String name,
        @NotNull CategoryKind kind,
        @Pattern(regexp = CategoryRules.ICON) String icon,
        @Pattern(regexp = CategoryRules.COLOR) String color) {}
