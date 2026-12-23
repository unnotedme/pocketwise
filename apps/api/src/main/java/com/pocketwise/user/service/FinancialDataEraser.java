package com.pocketwise.user.service;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hard-deletes a user's private financial records when they delete their account. Runs inside the
 * account-deletion transaction, so either everything goes or nothing does. Ordered child-first.
 * The user leaves their household first (HouseholdService.leaveOnAccountDeletion), so their shared
 * records are private again by the time they're erased. Household plans stay with the household;
 * contributions the user made to them are kept and shown as a former member's.
 */
@Component
public class FinancialDataEraser {

    private static final List<String> STATEMENTS = List.of(
            // Payments this user made on other members' shared bills: reopen those due dates if they're no
            // longer covered once the payment is gone.
            """
            UPDATE bill_occurrences o SET status = 'UPCOMING', updated_at = now()
            WHERE o.owner_user_id <> ? AND o.status = 'PAID' AND o.id IN (
                SELECT p.bill_occurrence_id FROM bill_payments p WHERE p.owner_user_id = ?)
              AND o.amount > (SELECT COALESCE(SUM(p2.amount), 0) FROM bill_payments p2
                              WHERE p2.bill_occurrence_id = o.id AND p2.owner_user_id <> ?)""",
            "DELETE FROM bill_payments WHERE owner_user_id = ?",
            "DELETE FROM bill_occurrences WHERE owner_user_id = ?",
            "DELETE FROM bills WHERE owner_user_id = ?",
            "DELETE FROM income_occurrences WHERE owner_user_id = ?",
            "DELETE FROM income_sources WHERE owner_user_id = ?",
            "DELETE FROM transactions WHERE owner_user_id = ?",
            "DELETE FROM transaction_imports WHERE owner_user_id = ?",
            "DELETE FROM category_rules WHERE owner_user_id = ?",
            "DELETE FROM recurring_dismissals WHERE owner_user_id = ?",
            "DELETE FROM financial_accounts WHERE owner_user_id = ?",
            // Tokens were already revoked at the provider and cleared (BankConnectionService).
            "DELETE FROM financial_connections WHERE owner_user_id = ?",
            "DELETE FROM budgets WHERE owner_user_id = ?",
            "DELETE FROM savings_goals WHERE owner_user_id = ?",
            "DELETE FROM categories WHERE owner_user_id = ?",
            // Reminders say things like "Hydro is due tomorrow, $84.12": personal data, so they go too.
            "DELETE FROM notifications WHERE user_id = ?",
            "DELETE FROM notification_preferences WHERE user_id = ?",
            "DELETE FROM notification_settings WHERE user_id = ?",
            "DELETE FROM push_subscriptions WHERE user_id = ?",
            // Links to Google/Apple accounts: without this the provider account would sign back in to a deleted user.
            "DELETE FROM user_identities WHERE user_id = ?");

    private final JdbcTemplate jdbc;

    public FinancialDataEraser(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void eraseAll(UUID userId) {
        for (String sql : STATEMENTS) {
            int placeholders = (int) sql.chars().filter(c -> c == '?').count();
            jdbc.update(sql, java.util.Collections.nCopies(placeholders, (Object) userId).toArray());
        }
    }
}
