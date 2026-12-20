package com.pocketwise.category.service;

import com.pocketwise.category.dto.CategoryRules;
import com.pocketwise.category.dto.CreateCategoryRequest;
import com.pocketwise.category.dto.UpdateCategoryRequest;
import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import com.pocketwise.category.repository.CategoryRepository;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final Clock clock;

    public CategoryService(CategoryRepository categories, Clock clock) {
        this.categories = categories;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Category> list(UUID userId) {
        return categories.findVisible(userId);
    }

    /**
     * Resolves a category the user may assign to a new record: a system default or one of their own,
     * not archived. Unknown or foreign ids are reported as validation errors (never revealing existence).
     */
    @Transactional(readOnly = true)
    public Category requireAssignable(UUID userId, UUID categoryId) {
        Category c = categories.findVisible(categoryId, userId)
                .orElseThrow(() -> ApiException.validation("Category not found"));
        if (c.isArchived()) {
            throw ApiException.validation("This category is archived");
        }
        return c;
    }

    @Transactional(readOnly = true)
    public Category requireVisible(UUID userId, UUID categoryId) {
        return categories.findVisible(categoryId, userId).orElseThrow(() -> ApiException.validation("Category not found"));
    }

    @Transactional
    public Category create(UUID userId, CreateCategoryRequest request) {
        String name = request.name().strip();
        if (categories.existsActiveName(userId, request.kind(), name, null)) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "You already have a category with this name");
        }
        String icon = request.icon() == null ? CategoryRules.DEFAULT_ICON : request.icon();
        String color = request.color() == null ? CategoryRules.DEFAULT_COLOR : request.color().toUpperCase(Locale.ROOT);
        return categories.save(new Category(userId, name, request.kind(), icon, color));
    }

    @Transactional
    public Category update(UUID userId, UUID categoryId, UpdateCategoryRequest request) {
        Category c = categories.findVisible(categoryId, userId).orElseThrow(ApiException::notFound);
        if (c.isSystem()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "Default categories can't be changed");
        }
        if (request.name() != null) {
            String name = request.name().strip();
            if (name.isEmpty()) {
                throw ApiException.validation("Name can't be blank");
            }
            if (categories.existsActiveName(userId, c.getKind(), name, c.getId())) {
                throw new ApiException(ErrorCode.ALREADY_EXISTS, "You already have a category with this name");
            }
            c.rename(name);
        }
        c.restyle(request.icon(), request.color() == null ? null : request.color().toUpperCase(Locale.ROOT));
        if (Boolean.TRUE.equals(request.archived())) {
            c.archive(clock.instant());
        } else if (Boolean.FALSE.equals(request.archived()) && c.isArchived()) {
            if (categories.existsActiveName(userId, c.getKind(), c.getName(), c.getId())) {
                throw new ApiException(ErrorCode.ALREADY_EXISTS, "You already have a category with this name");
            }
            c.unarchive();
        }
        return c;
    }

    public static boolean allowedFor(CategoryKind kind, String direction) {
        return switch (direction) {
            case "DEBIT" -> kind == CategoryKind.EXPENSE;
            // Credits may be income or a refund against an expense category.
            case "CREDIT" -> true;
            default -> false;
        };
    }
}
