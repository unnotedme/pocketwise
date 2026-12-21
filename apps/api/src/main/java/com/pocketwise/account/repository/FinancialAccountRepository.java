package com.pocketwise.account.repository;

import com.pocketwise.account.entity.FinancialAccount;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialAccountRepository extends JpaRepository<FinancialAccount, UUID> {

    @Query("select a from FinancialAccount a where a.ownerUserId = :userId order by a.archivedAt nulls first, lower(a.name)")
    List<FinancialAccount> findAllForOwner(@Param("userId") UUID userId);

    Optional<FinancialAccount> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    List<FinancialAccount> findByConnectionId(UUID connectionId);

    interface BalanceRow {
        UUID getId();

        BigDecimal getBalance();
    }

    /**
     * Current balance per account: stated balance + transactions entered after it was stated.
     * Credits add; debits and outgoing transfers subtract; incoming transfers add. Transactions that came from
     * (or were matched with) the bank are skipped: a linked account's stated balance is the bank's, which
     * already includes them. On a linked account, transactions the user entered that the bank hasn't confirmed
     * yet (from the last 7 days) still count, so a payment recorded before the bank shows it isn't forgotten.
     */
    @Query(nativeQuery = true, value = """
            SELECT a.id AS id,
                   a.opening_balance + COALESCE(SUM(
                       CASE
                           WHEN t.id IS NULL THEN 0
                           WHEN t.transfer_account_id = a.id THEN t.amount
                           WHEN t.direction = 'CREDIT' THEN t.amount
                           ELSE -t.amount
                       END), 0) AS balance
            FROM financial_accounts a
            LEFT JOIN transactions t
                   ON (t.account_id = a.id OR t.transfer_account_id = a.id)
                  AND t.deleted_at IS NULL
                  AND t.provider_transaction_id IS NULL
                  AND ((a.connection_id IS NULL
                        AND (t.transaction_date > a.opening_date
                             OR (t.transaction_date = a.opening_date AND t.created_at > a.balance_recorded_at)))
                       OR (a.connection_id IS NOT NULL AND t.transaction_date >= a.opening_date - 7))
            WHERE a.owner_user_id = :userId
            GROUP BY a.id, a.opening_balance
            """)
    List<BalanceRow> balances(@Param("userId") UUID userId);
}
