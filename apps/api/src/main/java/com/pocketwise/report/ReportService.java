package com.pocketwise.report;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.dashboard.DashboardQueries;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.household.service.HouseholdAccess;
import com.pocketwise.report.ReportDtos.CategorySpend;
import com.pocketwise.report.ReportDtos.CategoryTrend;
import com.pocketwise.report.ReportDtos.MonthTotals;
import com.pocketwise.report.ReportDtos.OwnershipSplit;
import com.pocketwise.report.ReportDtos.ReportResponse;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Income vs expenses by month, this month's spending by category, how the biggest categories moved, and private vs
 * shared spending. Uses the dashboard's definitions: spending is debits minus refunds, income is other credits,
 * transfers are neither, one currency at a time.
 */
@Service
public class ReportService {

    public static final int MAX_MONTHS = 24;
    static final int TREND_CATEGORIES = 5;

    private static final String FROM_OWN = """
            FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
            WHERE t.owner_user_id = :userId AND t.deleted_at IS NULL AND t.currency = :currency
              AND t.direction <> 'TRANSFER' AND t.transaction_date BETWEEN :from AND :to
            """;
    private static final String INCOME = """
            CASE WHEN t.direction = 'CREDIT' AND (c.kind IS NULL OR c.kind = 'INCOME') THEN t.amount ELSE 0 END""";

    private final NamedParameterJdbcTemplate jdbc;
    private final DashboardQueries dashboard;
    private final UserService users;
    private final UserDates dates;
    private final HouseholdAccess households;
    private final HouseholdRepository householdRepo;

    public ReportService(NamedParameterJdbcTemplate jdbc, DashboardQueries dashboard, UserService users, UserDates dates,
            HouseholdAccess households, HouseholdRepository householdRepo) {
        this.jdbc = jdbc;
        this.dashboard = dashboard;
        this.users = users;
        this.dates = dates;
        this.households = households;
        this.householdRepo = householdRepo;
    }

    /** {@code month}: the month the breakdowns are for, and the last month of the window (default: this month). */
    @Transactional(readOnly = true)
    public ReportResponse report(UUID userId, YearMonth month, int months) {
        if (months < 1 || months > MAX_MONTHS) {
            throw ApiException.validation("Choose between 1 and " + MAX_MONTHS + " months");
        }
        User user = users.requireActive(userId);
        String currency = user.getDefaultCurrency();
        YearMonth current = YearMonth.from(dates.today(user.getTimezone()));
        YearMonth end = month == null ? current : month;
        if (end.isAfter(current)) {
            throw ApiException.validation("Reports can't look into future months");
        }
        YearMonth start = end.minusMonths(months - 1L);
        LocalDate from = start.atDay(1);
        LocalDate to = end.atEndOfMonth();
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("userId", userId).addValue("currency", currency)
                .addValue("from", from).addValue("to", to);

        // Income vs expenses per month (missing months are zero).
        Map<YearMonth, BigDecimal[]> byMonth = new LinkedHashMap<>();
        for (YearMonth m = start; !m.isAfter(end); m = m.plusMonths(1)) {
            byMonth.put(m, new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
        }
        jdbc.query("SELECT date_trunc('month', t.transaction_date)::date AS m, SUM(" + INCOME + ") AS income, SUM("
                + DashboardQueries.SPENT + ") AS spent " + FROM_OWN + " GROUP BY 1", p, rs -> {
                    YearMonth m = YearMonth.from(rs.getObject("m", LocalDate.class));
                    byMonth.put(m, new BigDecimal[] {rs.getBigDecimal("income"), rs.getBigDecimal("spent")});
                });
        List<MonthTotals> monthTotals = new ArrayList<>();
        boolean hasData = false;
        for (var e : byMonth.entrySet()) {
            BigDecimal income = e.getValue()[0];
            BigDecimal spent = e.getValue()[1];
            hasData |= income.signum() != 0 || spent.signum() != 0;
            monthTotals.add(new MonthTotals(e.getKey().toString(), MoneyMath.format(income), MoneyMath.format(spent),
                    MoneyMath.format(income.subtract(spent)), !e.getKey().isBefore(current)));
        }

        // Category names and colours (the user's own and the defaults; archived ones still label old spending).
        Map<UUID, String[]> labels = new HashMap<>();
        jdbc.query("SELECT id, name, color FROM categories WHERE owner_user_id IS NULL OR owner_user_id = :userId", p,
                rs -> {
                    labels.put(rs.getObject("id", UUID.class), new String[] {rs.getString("name"), rs.getString("color")});
                });

        // This month's spending by category.
        List<DashboardQueries.CategoryTotal> monthCats = dashboard.spendingByCategory(userId, currency, end.atDay(1),
                end.atEndOfMonth());
        BigDecimal monthTotal = monthCats.stream().map(DashboardQueries.CategoryTotal::amount).reduce(BigDecimal.ZERO,
                BigDecimal::add);
        List<CategorySpend> categories = monthCats.stream().map(ct -> {
            String[] l = label(labels, ct.categoryId());
            return new CategorySpend(ct.categoryId(), l[0], l[1], MoneyMath.format(ct.amount()), percent(ct.amount(), monthTotal));
        }).toList();

        // The biggest categories over the window, month by month.
        Map<UUID, BigDecimal[]> trend = new LinkedHashMap<>();
        Map<UUID, BigDecimal> windowTotals = new HashMap<>();
        List<YearMonth> monthList = new ArrayList<>(byMonth.keySet());
        jdbc.query("SELECT t.category_id, date_trunc('month', t.transaction_date)::date AS m, SUM(" + DashboardQueries.SPENT
                + ") AS spent " + FROM_OWN + " GROUP BY 1, 2", p, rs -> {
                    UUID cat = rs.getObject("category_id", UUID.class);
                    int idx = monthList.indexOf(YearMonth.from(rs.getObject("m", LocalDate.class)));
                    BigDecimal spent = rs.getBigDecimal("spent");
                    trend.computeIfAbsent(cat, k -> zeros(monthList.size()))[idx] = spent;
                    windowTotals.merge(cat, spent, BigDecimal::add);
                });
        List<CategoryTrend> trends = windowTotals.entrySet().stream()
                .filter(e -> e.getValue().signum() > 0)
                .sorted(Map.Entry.<UUID, BigDecimal>comparingByValue().reversed()
                        .thenComparing(e -> label(labels, e.getKey())[0]))
                .limit(TREND_CATEGORIES)
                .map(e -> {
                    String[] l = label(labels, e.getKey());
                    List<String> amounts = new ArrayList<>();
                    for (BigDecimal b : trend.get(e.getKey())) amounts.add(MoneyMath.format(b));
                    return new CategoryTrend(e.getKey(), l[0], l[1], amounts);
                }).toList();

        return new ReportResponse(currency, from, to, end.toString(),
                dashboard.hasOtherCurrencyActivity(userId, currency, from, to), hasData, monthTotals, categories, trends,
                ownership(userId, currency, end));
    }

    private OwnershipSplit ownership(UUID userId, String currency, YearMonth month) {
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("userId", userId).addValue("currency", currency)
                .addValue("from", month.atDay(1)).addValue("to", month.atEndOfMonth());
        Map<String, BigDecimal> mine = new HashMap<>();
        jdbc.query("SELECT t.ownership, SUM(" + DashboardQueries.SPENT + ") AS spent " + FROM_OWN + " GROUP BY 1", p,
                rs -> {
                    mine.put(rs.getString("ownership"), rs.getBigDecimal("spent"));
                });
        String householdShared = null;
        String householdName = null;
        UUID householdId = households.householdIdOrNull(userId);
        if (householdId != null) {
            var household = householdRepo.findById(householdId).orElse(null);
            if (household != null && Objects.equals(household.getCurrency(), currency)) {
                householdName = household.getName();
                BigDecimal shared = jdbc.queryForObject("""
                        SELECT COALESCE(SUM(""" + DashboardQueries.SPENT + """
                        ), 0) FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
                        WHERE t.household_id = :householdId AND t.ownership = 'SHARED' AND t.deleted_at IS NULL
                          AND t.currency = :currency AND t.direction <> 'TRANSFER'
                          AND t.transaction_date BETWEEN :from AND :to
                        """, p.addValue("householdId", householdId), BigDecimal.class);
                householdShared = MoneyMath.format(shared);
            }
        }
        return new OwnershipSplit(MoneyMath.format(mine.getOrDefault("PRIVATE", BigDecimal.ZERO)),
                MoneyMath.format(mine.getOrDefault("SHARED", BigDecimal.ZERO)), householdShared, householdName);
    }

    private static String[] label(Map<UUID, String[]> labels, UUID id) {
        if (id == null) return new String[] {"Uncategorized", "#8A938C"};
        return labels.getOrDefault(id, new String[] {"Other", "#8A938C"});
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] a = new BigDecimal[n];
        java.util.Arrays.fill(a, BigDecimal.ZERO);
        return a;
    }

    static int percent(BigDecimal part, BigDecimal total) {
        if (total.signum() <= 0) return 0;
        return part.multiply(BigDecimal.valueOf(100)).divide(total, 0, RoundingMode.HALF_UP).intValue();
    }
}
