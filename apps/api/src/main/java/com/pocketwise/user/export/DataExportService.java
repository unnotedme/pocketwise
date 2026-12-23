package com.pocketwise.user.export;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Download my data" (PIPEDA individual access). One JSON document with everything this user entered or that we hold
 * about them. Left out: secrets and internal keys (password hash, bank access tokens, push credentials, provider IDs,
 * IP hashes), and other household members' records (theirs to request).
 */
@Service
public class DataExportService {

    /** table, owner column, extra filter, keys removed from each row. */
    private record Section(String name, String sql) {}

    private static String rows(String table, String ownerColumn, String where, String... dropKeys) {
        String drop = dropKeys.length == 0 ? "" : " - ARRAY[" + String.join(",", java.util.Arrays.stream(dropKeys).map(k -> "'" + k + "'").toList()) + "]";
        return "SELECT coalesce(jsonb_agg(to_jsonb(t) - '" + ownerColumn + "'"+ drop + "), '[]'::jsonb) FROM "
                + table + " t WHERE t." + ownerColumn + " = ?" + (where.isEmpty() ? "" : " AND " + where);
    }

    private static final List<Section> SECTIONS = List.of(
            new Section("profile", """
                    SELECT to_jsonb(p) FROM (SELECT email, display_name, email_verified_at, default_currency, timezone, locale,
                        budgeting_mode, onboarding_completed_at, created_at FROM users WHERE id = ?) p"""),
            new Section("signInMethods", """
                    SELECT coalesce(jsonb_agg(jsonb_build_object('provider', provider, 'linkedAt', created_at, 'lastUsedAt', last_used_at)), '[]'::jsonb)
                    FROM user_identities WHERE user_id = ?"""),
            new Section("consents", rows("user_consents", "user_id", "", "id", "ip_hash")),
            new Section("accounts", rows("financial_accounts", "owner_user_id", "", "provider_account_id", "connection_id")),
            new Section("bankConnections", """
                    SELECT coalesce(jsonb_agg(jsonb_build_object('provider', provider, 'institution', institution_name, 'status', status,
                        'connectedAt', created_at, 'lastSyncedAt', last_synced_at, 'revokedAt', revoked_at) ORDER BY created_at), '[]'::jsonb)
                    FROM financial_connections WHERE owner_user_id = ?"""),
            new Section("categories", rows("categories", "owner_user_id", "")),
            new Section("transactions", rows("transactions", "owner_user_id", "t.deleted_at IS NULL", "deleted_at", "provider_transaction_id")),
            new Section("incomeSources", rows("income_sources", "owner_user_id", "")),
            new Section("incomeOccurrences", rows("income_occurrences", "owner_user_id", "")),
            new Section("bills", rows("bills", "owner_user_id", "")),
            new Section("billOccurrences", rows("bill_occurrences", "owner_user_id", "")),
            new Section("billPayments", rows("bill_payments", "owner_user_id", "")),
            new Section("categoryRules", rows("category_rules", "owner_user_id", "")),
            new Section("statementImports", rows("transaction_imports", "owner_user_id", "")),
            new Section("notBillsDismissals", rows("recurring_dismissals", "owner_user_id", "")),
            new Section("budgets", rows("budgets", "owner_user_id", "")),
            new Section("savingsGoals", rows("savings_goals", "owner_user_id", "")),
            new Section("savingsContributions", rows("savings_contributions", "user_id", "")),
            new Section("householdMemberships", """
                    SELECT coalesce(jsonb_agg(jsonb_build_object('household', h.name, 'role', m.role, 'status', m.status,
                        'joinedAt', m.joined_at, 'endedAt', m.ended_at) ORDER BY m.created_at), '[]'::jsonb)
                    FROM household_members m JOIN households h ON h.id = m.household_id WHERE m.user_id = ?"""),
            new Section("householdSettlements", """
                    SELECT coalesce(jsonb_agg(to_jsonb(t) - 'deleted_at'), '[]'::jsonb) FROM household_settlements t
                    WHERE t.deleted_at IS NULL AND ?::uuid IN (t.from_user_id, t.to_user_id)"""),
            new Section("notifications", rows("notifications", "user_id", "", "idempotency_key")),
            new Section("notificationSettings", rows("notification_settings", "user_id", "")),
            new Section("notificationPreferences", rows("notification_preferences", "user_id", "")));

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Clock clock;

    public DataExportService(JdbcTemplate jdbc, AuditService audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** The export as a JSON string (built by Postgres, so amounts keep their exact decimal form). */
    @Transactional(readOnly = true)
    public String export(UUID userId, String ip) {
        StringBuilder json = new StringBuilder("{\"format\":\"pocketwise-export-v1\",\"exportedAt\":\"")
                .append(clock.instant()).append('"');
        for (Section s : SECTIONS) {
            String part = jdbc.queryForObject(s.sql(), String.class, userId);
            json.append(",\"").append(s.name()).append("\":").append(part == null ? "null" : part);
        }
        // Long form: written in its own transaction, since this one is read-only.
        audit.record(AuditAction.DATA_EXPORTED, userId, "user", userId, java.util.Map.of(), ip);
        return json.append('}').toString();
    }
}
