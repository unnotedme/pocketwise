package com.pocketwise.category.dto;

public final class CategoryRules {
    /** Icon key from the shared icon set (lucide names), not free-form markup. */
    public static final String ICON = "^[a-z0-9-]{1,40}$";
    public static final String COLOR = "^#[0-9A-Fa-f]{6}$";
    public static final String DEFAULT_ICON = "tag";
    public static final String DEFAULT_COLOR = "#8C958F";

    private CategoryRules() {}
}
