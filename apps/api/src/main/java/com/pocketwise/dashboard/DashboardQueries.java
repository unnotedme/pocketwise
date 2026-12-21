package com.pocketwise.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Read-only aggregates over transactions, in one currency. Spending = debits minus refunds
 * (credits in an expense category). Income = other credits. Transfers are neither.
 */
@Component
public class DashboardQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public DashboardQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Totals(BigDecimal spent, BigDecimal income) {}

    public record CategoryTotal(UUID categoryId, BigDecimal amount) {}

    public record DayTotal(LocalDate date, BigDecimal spent, BigDecimal income) {}

    private static final String BASE = """
            FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
            WHERE t.owner_user_id = :userId AND t.deleted_at IS NULL AND t.currency = :currency
              AND t.transaction_date BETWEEN :from AND :to
            """;

    /** Spending contribution of one row: debits, minus refunds (credits in an expense category). */
    public static final String SPENT = """
            CASE WHEN t.direction = 'DEBIT' THEN t.amount
                 WHEN t.direction = 'CREDIT' AND c.kind = 'EXPENSE' THEN -t.amount ELSE 0 END""";

    private static final String INCOME = """
            CASE WHEN t.direction = 'CREDIT' AND (c.kind IS NULL OR c.kind = 'INCOME') THEN t.amount ELSE 0 END""";

    public Totals totals(UUID userId, String currency, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(" + SPENT + "), 0) AS spent, COALESCE(SUM(" + INCOME + "), 0) AS income "
                + BASE, params(userId, currency, from, to),
                (rs, i) -> new Totals(rs.getBigDecimal("spent"), rs.getBigDecimal("income")));
    }

    public List<CategoryTotal> spendingByCategory(UUID userId, String currency, LocalDate from, LocalDate to) {
        return jdbc.query("SELECT t.category_id, SUM(" + SPENT + ") AS amount " + BASE
                        + " AND (t.direction = 'DEBIT' OR (t.direction = 'CREDIT' AND c.kind = 'EXPENSE'))"
                        + " GROUP BY t.category_id HAVING SUM(" + SPENT + ") > 0 ORDER BY amount DESC",
                params(userId, currency, from, to),
                (rs, i) -> new CategoryTotal(rs.getObject("category_id", UUID.class), rs.getBigDecimal("amount")));
    }

    public List<DayTotal> dailyTotals(UUID userId, String currency, LocalDate from, LocalDate to) {
        return jdbc.query("SELECT t.transaction_date AS day, SUM(" + SPENT + ") AS spent, SUM(" + INCOME + ") AS income "
                        + BASE + " AND t.direction <> 'TRANSFER' GROUP BY t.transaction_date ORDER BY t.transaction_date",
                params(userId, currency, from, to),
                (rs, i) -> new DayTotal(rs.getObject("day", LocalDate.class), rs.getBigDecimal("spent"),
                        rs.getBigDecimal("income")));
    }

    /** True when the user has activity in another currency that the single-currency totals leave out. */
    public boolean hasOtherCurrencyActivity(UUID userId, String currency, LocalDate from, LocalDate to) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM transactions t WHERE t.owner_user_id = :userId AND t.deleted_at IS NULL
                                 AND t.currency <> :currency AND t.transaction_date BETWEEN :from AND :to)
                    OR EXISTS (SELECT 1 FROM financial_accounts a WHERE a.owner_user_id = :userId
                                 AND a.archived_at IS NULL AND a.currency <> :currency)
                """, params(userId, currency, from, to), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public boolean hasTransactions(UUID userId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM transactions WHERE owner_user_id = :userId AND deleted_at IS NULL)",
                Map.of("userId", userId), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    private static Map<String, Object> params(UUID userId, String currency, LocalDate from, LocalDate to) {
        return Map.of("userId", userId, "currency", currency, "from", from, "to", to);
    }
}
