package com.pocketwise.budget.service;

import com.pocketwise.dashboard.DashboardQueries;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Spending by category for a period, using the dashboard's definition (debits minus refunds, transfers
 * excluded). The null key holds uncategorized spending.
 */
@Component
public class SpendingTotals {

    private static final String SELECT = "SELECT t.category_id, SUM(" + DashboardQueries.SPENT + ") AS amount "
            + "FROM transactions t LEFT JOIN categories c ON c.id = t.category_id "
            + "WHERE t.deleted_at IS NULL AND t.currency = :currency AND t.direction <> 'TRANSFER' "
            + "AND t.transaction_date BETWEEN :from AND :to ";

    private final NamedParameterJdbcTemplate jdbc;

    public SpendingTotals(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Everything the user entered, private and shared. */
    public Map<UUID, BigDecimal> personal(UUID userId, String currency, LocalDate from, LocalDate to) {
        return query("AND t.owner_user_id = :id", userId, currency, from, to);
    }

    /** Every member's shared transactions in the household. */
    public Map<UUID, BigDecimal> household(UUID householdId, String currency, LocalDate from, LocalDate to) {
        return query("AND t.household_id = :id AND t.ownership = 'SHARED'", householdId, currency, from, to);
    }

    /** Shared spending per member (who entered it). */
    public Map<UUID, BigDecimal> householdByMember(UUID householdId, String currency, LocalDate from, LocalDate to) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        jdbc.query("SELECT t.owner_user_id AS k, SUM(" + DashboardQueries.SPENT + ") AS amount "
                        + "FROM transactions t LEFT JOIN categories c ON c.id = t.category_id "
                        + "WHERE t.deleted_at IS NULL AND t.currency = :currency AND t.direction <> 'TRANSFER' "
                        + "AND t.transaction_date BETWEEN :from AND :to "
                        + "AND t.household_id = :id AND t.ownership = 'SHARED' GROUP BY t.owner_user_id",
                params(householdId, currency, from, to),
                rs -> {
                    result.put(rs.getObject("k", UUID.class), rs.getBigDecimal("amount"));
                });
        return result;
    }

    /** True when shared transactions this period use a currency other than the household's (left out of totals). */
    public boolean householdHasOtherCurrency(UUID householdId, String currency, LocalDate from, LocalDate to) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM transactions t WHERE t.household_id = :id AND t.ownership = 'SHARED'
                  AND t.deleted_at IS NULL AND t.currency <> :currency AND t.transaction_date BETWEEN :from AND :to)
                """, params(householdId, currency, from, to), Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    public static BigDecimal total(Map<UUID, BigDecimal> byCategory) {
        return byCategory.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Map<UUID, BigDecimal> query(String where, UUID id, String currency, LocalDate from, LocalDate to) {
        Map<UUID, BigDecimal> result = new HashMap<>();
        jdbc.query(SELECT + where + " GROUP BY t.category_id", params(id, currency, from, to),
                rs -> {
                    result.put(rs.getObject("category_id", UUID.class), rs.getBigDecimal("amount"));
                });
        return result;
    }

    private static MapSqlParameterSource params(UUID id, String currency, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource().addValue("id", id).addValue("currency", currency).addValue("from", from)
                .addValue("to", to);
    }
}
