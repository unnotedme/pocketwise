package com.pocketwise.category.rule;

import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import com.pocketwise.category.repository.CategoryRepository;
import com.pocketwise.category.rule.CategoryRuleDtos.CategoryRuleRequest;
import com.pocketwise.category.rule.CategoryRuleDtos.CategoryRuleResponse;
import com.pocketwise.category.service.CategoryService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Category rules: "descriptions containing X go in category Y". Expense categories apply to money out
 * (DEBIT) and income categories to money in (CREDIT), so a rule never turns income into a refund. When
 * several rules match, the longest (most specific) match text wins.
 */
@Service
public class CategoryRuleService {

    public static final int MAX_RULES = 200;

    private final CategoryRuleRepository rules;
    private final CategoryService categories;
    private final CategoryRepository categoryRepository;
    private final NamedParameterJdbcTemplate jdbc;

    public CategoryRuleService(CategoryRuleRepository rules, CategoryService categories,
            CategoryRepository categoryRepository, NamedParameterJdbcTemplate jdbc) {
        this.rules = rules;
        this.categories = categories;
        this.categoryRepository = categoryRepository;
        this.jdbc = jdbc;
    }

    /** Picks a category for a description and direction ("DEBIT"/"CREDIT"), or null. */
    @FunctionalInterface
    public interface Matcher {
        UUID categoryFor(String description, String direction);
    }

    @Transactional(readOnly = true)
    public List<CategoryRuleResponse> list(UUID userId) {
        List<CategoryRule> all = rules.findByOwnerUserIdOrderByMatchTextAsc(userId);
        Map<UUID, String> names = new HashMap<>();
        categoryRepository.findAllById(all.stream().map(CategoryRule::getCategoryId).toList())
                .forEach(c -> names.put(c.getId(), c.getName()));
        return all.stream().map(r -> new CategoryRuleResponse(r.getId(), r.getMatchText(), r.getCategoryId(),
                names.get(r.getCategoryId()), 0)).toList();
    }

    @Transactional
    public CategoryRuleResponse create(UUID userId, CategoryRuleRequest request) {
        String match = requireMatchText(request.matchText());
        Category category = categories.requireAssignable(userId, request.categoryId());
        if (rules.findByOwnerUserIdAndMatchText(userId, match).isPresent()) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "You already have a rule for “" + match + "”");
        }
        if (rules.findByOwnerUserIdOrderByMatchTextAsc(userId).size() >= MAX_RULES) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "You can have up to " + MAX_RULES + " rules");
        }
        CategoryRule rule = rules.save(new CategoryRule(userId, match, category.getId()));
        int applied = Boolean.TRUE.equals(request.applyToExisting()) ? applyToUncategorized(userId, rule, category) : 0;
        return new CategoryRuleResponse(rule.getId(), rule.getMatchText(), category.getId(), category.getName(), applied);
    }

    @Transactional
    public CategoryRuleResponse update(UUID userId, UUID id, CategoryRuleRequest request) {
        CategoryRule rule = rules.findByIdAndOwnerUserId(id, userId).orElseThrow(ApiException::notFound);
        String match = requireMatchText(request.matchText());
        Category category = categories.requireAssignable(userId, request.categoryId());
        rules.findByOwnerUserIdAndMatchText(userId, match).filter(other -> !other.getId().equals(id)).ifPresent(other -> {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "You already have a rule for “" + match + "”");
        });
        rule.update(match, category.getId());
        int applied = Boolean.TRUE.equals(request.applyToExisting()) ? applyToUncategorized(userId, rule, category) : 0;
        return new CategoryRuleResponse(rule.getId(), rule.getMatchText(), category.getId(), category.getName(), applied);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        rules.delete(rules.findByIdAndOwnerUserId(id, userId).orElseThrow(ApiException::notFound));
    }

    /** Loads the user's rules once; use for many transactions (an import, a bank sync). */
    @Transactional(readOnly = true)
    public Matcher matcher(UUID userId) {
        List<CategoryRule> all = rules.findByOwnerUserIdOrderByMatchTextAsc(userId).stream()
                .sorted(Comparator.comparingInt((CategoryRule r) -> r.getMatchText().length()).reversed()).toList();
        if (all.isEmpty()) {
            return (description, direction) -> null;
        }
        Map<UUID, CategoryKind> kinds = new HashMap<>();
        categoryRepository.findAllById(all.stream().map(CategoryRule::getCategoryId).toList()).stream()
                .filter(c -> !c.isArchived()).forEach(c -> kinds.put(c.getId(), c.getKind()));
        return (description, direction) -> {
            if (description == null || direction == null) {
                return null;
            }
            for (CategoryRule r : all) {
                CategoryKind kind = kinds.get(r.getCategoryId());
                if (kind != null && appliesTo(kind, direction) && r.matches(description)) {
                    return r.getCategoryId();
                }
            }
            return null;
        };
    }

    /** One-off match for a single transaction. */
    @Transactional(readOnly = true)
    public Optional<UUID> categoryFor(UUID userId, String description, String direction) {
        return Optional.ofNullable(matcher(userId).categoryFor(description, direction));
    }

    static boolean appliesTo(CategoryKind kind, String direction) {
        return switch (direction) {
            case "DEBIT" -> kind == CategoryKind.EXPENSE;
            case "CREDIT" -> kind == CategoryKind.INCOME;
            default -> false;
        };
    }

    private int applyToUncategorized(UUID userId, CategoryRule rule, Category category) {
        String direction = category.getKind() == CategoryKind.EXPENSE ? "DEBIT" : "CREDIT";
        String needle = rule.getMatchText().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return jdbc.update("""
                UPDATE transactions SET category_id = :category, updated_at = now()
                WHERE owner_user_id = :userId AND deleted_at IS NULL AND category_id IS NULL AND direction = :direction
                  AND lower(regexp_replace(btrim(description), '\\s+', ' ', 'g')) LIKE '%' || :needle || '%' ESCAPE '\\'
                """, Map.of("category", category.getId(), "userId", userId, "direction", direction, "needle", needle));
    }

    private static String requireMatchText(String raw) {
        String match = CategoryRule.normalize(raw);
        if (match.length() < 2) {
            throw ApiException.validation("Use at least 2 characters, like part of the store's name");
        }
        return match;
    }
}
