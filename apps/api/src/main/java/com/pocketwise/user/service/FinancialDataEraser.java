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
 * Shared household data (Milestone 3) will need its own transfer/delete rules.
 */
@Component
public class FinancialDataEraser {

    private static final List<String> STATEMENTS = List.of(
            "DELETE FROM bill_payments WHERE owner_user_id = ?",
            "DELETE FROM bill_occurrences WHERE owner_user_id = ?",
            "DELETE FROM bills WHERE owner_user_id = ?",
            "DELETE FROM income_occurrences WHERE owner_user_id = ?",
            "DELETE FROM income_sources WHERE owner_user_id = ?",
            "DELETE FROM transactions WHERE owner_user_id = ?",
            "DELETE FROM financial_accounts WHERE owner_user_id = ?",
            "DELETE FROM categories WHERE owner_user_id = ?");

    private final JdbcTemplate jdbc;

    public FinancialDataEraser(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void eraseAll(UUID userId) {
        STATEMENTS.forEach(sql -> jdbc.update(sql, userId));
    }
}
