package com.pocketwise.budget.service;

import com.pocketwise.budget.dto.BudgetDtos.BudgetRequest;
import com.pocketwise.budget.dto.BudgetDtos.BudgetResponse;
import com.pocketwise.budget.dto.BudgetDtos.BudgetState;
import com.pocketwise.budget.entity.Budget;
import com.pocketwise.budget.repository.BudgetRepository;
import com.pocketwise.category.entity.Category;
import com.pocketwise.category.entity.CategoryKind;
import com.pocketwise.category.repository.CategoryRepository;
import com.pocketwise.category.service.CategoryService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.PlanScope;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.household.entity.Household;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.household.service.HouseholdAccess;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Monthly budgets with judgment-free progress (PRD 2: "You've used 92% of this budget"). */
@Service
public class BudgetService {

    public static final YearMonth EARLIEST_MONTH = YearMonth.of(2000, 1);
    public static final YearMonth LATEST_MONTH = YearMonth.of(2100, 12);

    private final BudgetRepository budgets;
    private final CategoryService categories;
    private final CategoryRepository categoryRepository;
    private final HouseholdAccess households;
    private final HouseholdRepository householdRepository;
    private final SpendingTotals spending;
    private final UserService users;
    private final UserDates dates;
    private final Clock clock;

    public BudgetService(BudgetRepository budgets, CategoryService categories, CategoryRepository categoryRepository,
            HouseholdAccess households, HouseholdRepository householdRepository, SpendingTotals spending,
            UserService users, UserDates dates, Clock clock) {
        this.budgets = budgets;
        this.categories = categories;
        this.categoryRepository = categoryRepository;
        this.households = households;
        this.householdRepository = householdRepository;
        this.spending = spending;
        this.users = users;
        this.dates = dates;
        this.clock = clock;
    }

    /** Your personal budgets, then your household's, with progress for {@code month} (default: this month). */
    @Transactional(readOnly = true)
    public List<BudgetResponse> list(UUID userId, YearMonth month) {
        User user = users.requireActive(userId);
        YearMonth ym = month(user, month);
        List<BudgetResponse> result = new ArrayList<>(progress(userId, budgets.findPersonal(userId), ym));
        UUID householdId = households.householdIdOrNull(userId);
        if (householdId != null) {
            result.addAll(progress(userId, budgets.findHousehold(householdId), ym));
        }
        return result;
    }

    /** Household budgets only (household dashboard). */
    @Transactional(readOnly = true)
    public List<BudgetResponse> household(UUID userId, UUID householdId, YearMonth month) {
        return progress(userId, budgets.findHousehold(householdId), month);
    }

    @Transactional
    public BudgetResponse create(UUID userId, BudgetRequest r) {
        User user = users.requireActive(userId);
        Budget b;
        if (r.scope() == PlanScope.HOUSEHOLD) {
            UUID householdId = households.requireMembership(userId).householdId();
            Household h = householdRepository.findById(householdId).orElseThrow();
            b = Budget.household(householdId, userId, h.getCurrency());
        } else {
            b = Budget.personal(userId, user.getDefaultCurrency());
        }
        apply(userId, b, r);
        budgets.save(b);
        return progress(userId, List.of(b), YearMonth.from(dates.today(user.getTimezone()))).getFirst();
    }

    @Transactional
    public BudgetResponse update(UUID userId, UUID budgetId, BudgetRequest r) {
        User user = users.requireActive(userId);
        Budget b = requireEditable(userId, budgetId);
        apply(userId, b, r);
        budgets.flush();
        return progress(userId, List.of(b), YearMonth.from(dates.today(user.getTimezone()))).getFirst();
    }

    @Transactional
    public void delete(UUID userId, UUID budgetId) {
        users.requireActive(userId);
        requireEditable(userId, budgetId).archive(clock.instant());
    }

    private void apply(UUID userId, Budget b, BudgetRequest r) {
        UUID categoryId = r.categoryId();
        if (categoryId != null && !categoryId.equals(b.getCategoryId())) {
            Category c = categories.requireAssignable(userId, categoryId);
            if (c.getKind() != CategoryKind.EXPENSE) {
                throw ApiException.validation("Choose an expense category");
            }
            if (b.scope() == PlanScope.HOUSEHOLD && c.getOwnerUserId() != null) {
                throw ApiException.validation("Household budgets use the default categories every member shares");
            }
        }
        List<Budget> siblings = b.scope() == PlanScope.HOUSEHOLD ? budgets.findHousehold(b.getHouseholdId())
                : budgets.findPersonal(b.getOwnerUserId());
        boolean duplicate = siblings.stream()
                .anyMatch(o -> !o.getId().equals(b.getId()) && Objects.equals(o.getCategoryId(), categoryId));
        if (duplicate) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, categoryId == null
                    ? "There's already an overall budget here" : "There's already a budget for this category");
        }
        b.apply(categoryId, MoneyMath.parse(r.amount().strip()), r.warnAtPercent() == null ? 80 : r.warnAtPercent());
    }

    private Budget requireEditable(UUID userId, UUID budgetId) {
        Budget b = budgets.findActive(budgetId).orElseThrow(ApiException::notFound);
        if (!canEdit(userId, b, households.householdIdOrNull(userId))) {
            throw ApiException.notFound();
        }
        return b;
    }

    private static boolean canEdit(UUID userId, Budget b, UUID myHouseholdId) {
        return b.scope() == PlanScope.PERSONAL ? userId.equals(b.getOwnerUserId())
                : b.getHouseholdId().equals(myHouseholdId);
    }

    private List<BudgetResponse> progress(UUID userId, List<Budget> list, YearMonth ym) {
        if (list.isEmpty()) {
            return List.of();
        }
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        Map<String, Map<UUID, BigDecimal>> cache = new HashMap<>();
        Map<UUID, String> names = new HashMap<>();
        categoryRepository.findAllById(list.stream().map(Budget::getCategoryId).filter(Objects::nonNull).toList())
                .forEach(c -> names.put(c.getId(), c.getName()));
        return list.stream().map(b -> {
            String key = b.scope() + ":" + (b.scope() == PlanScope.HOUSEHOLD ? b.getHouseholdId() : b.getOwnerUserId())
                    + ":" + b.getCurrency();
            Map<UUID, BigDecimal> byCategory = cache.computeIfAbsent(key, k -> b.scope() == PlanScope.HOUSEHOLD
                    ? spending.household(b.getHouseholdId(), b.getCurrency(), from, to)
                    : spending.personal(b.getOwnerUserId(), b.getCurrency(), from, to));
            BigDecimal spent = (b.getCategoryId() == null ? SpendingTotals.total(byCategory)
                    : byCategory.getOrDefault(b.getCategoryId(), BigDecimal.ZERO)).max(BigDecimal.ZERO);
            return toResponse(b, spent, names.get(b.getCategoryId()), from, to, true);
        }).toList();
    }

    static BudgetResponse toResponse(Budget b, BigDecimal spent, String categoryName, LocalDate from, LocalDate to,
            boolean editable) {
        BigDecimal limit = b.getAmount();
        BigDecimal remaining = limit.subtract(spent);
        int percent = spent.multiply(BigDecimal.valueOf(100)).divide(limit, 0, RoundingMode.FLOOR).intValue();
        BudgetState state = spent.compareTo(limit) > 0 ? BudgetState.OVER
                : percent >= b.getWarnAtPercent() ? BudgetState.NEARING : BudgetState.ON_TRACK;
        String summary = state == BudgetState.OVER
                ? "You're " + money(remaining.negate(), b.getCurrency()) + " over this budget this month."
                : "You've used " + percent + "% of this budget. " + money(remaining, b.getCurrency()) + " left.";
        return new BudgetResponse(b.getId(), b.scope(), b.getCategoryId(),
                b.getCategoryId() == null ? null : categoryName, MoneyMath.format(limit), b.getCurrency(),
                b.getWarnAtPercent(), from, to, MoneyMath.format(spent), MoneyMath.format(remaining), percent, state,
                summary, editable);
    }

    private static String money(BigDecimal amount, String currency) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.CANADA);
        f.setCurrency(Currency.getInstance(currency));
        return f.format(amount);
    }

    private YearMonth month(User user, YearMonth requested) {
        YearMonth ym = requested != null ? requested : YearMonth.from(dates.today(user.getTimezone()));
        if (ym.isBefore(EARLIEST_MONTH) || ym.isAfter(LATEST_MONTH)) {
            throw ApiException.validation("month must be between 2000-01 and 2100-12");
        }
        return ym;
    }
}
