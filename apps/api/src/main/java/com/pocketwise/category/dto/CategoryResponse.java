package com.pocketwise.category.dto;

import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import java.util.UUID;

public record CategoryResponse(UUID id, String name, CategoryKind kind, String icon, String color, boolean system,
        boolean archived) {

    public static CategoryResponse from(Category c) {
        return new CategoryResponse(c.getId(), c.getName(), c.getKind(), c.getIcon(), c.getColor(), c.isSystem(),
                c.isArchived());
    }
}
