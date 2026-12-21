package com.pocketwise.transaction.repository;

import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import com.pocketwise.transaction.entity.Transaction;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionRepository extends JpaRepository<Transaction, UUID>, JpaSpecificationExecutor<Transaction> {

    @Query("select t from Transaction t where t.id = :id and t.ownerUserId = :userId and t.deletedAt is null")
    Optional<Transaction> findActive(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select t from Transaction t where t.id = :id and t.deletedAt is null")
    Optional<Transaction> findNotDeleted(@Param("id") UUID id);

    @Query("""
            select t from Transaction t where t.ownerUserId = :userId and t.deletedAt is null
            order by t.transactionDate desc, t.createdAt desc
            """)
    List<Transaction> findRecent(@Param("userId") UUID userId, Pageable pageable);

    /** Includes soft-deleted rows, so a transaction the user removed is never imported again. */
    @Query("select t from Transaction t where t.accountId = :accountId and t.providerTransactionId = :pid")
    Optional<Transaction> findByProviderId(@Param("accountId") UUID accountId, @Param("pid") String providerTransactionId);

    @Query("""
            select t from Transaction t where t.accountId in :accountIds and t.providerTransactionId = :pid
            and t.deletedAt is null
            """)
    List<Transaction> findActiveByProviderId(@Param("accountIds") Collection<UUID> accountIds,
            @Param("pid") String providerTransactionId);

    /** Transactions the user entered on this account that the bank hasn't confirmed yet, near a date. */
    @Query("""
            select t from Transaction t where t.ownerUserId = :userId and t.accountId = :accountId
            and t.providerTransactionId is null and t.deletedAt is null and t.direction = :direction
            and t.amount = :amount and t.transactionDate between :from and :to
            """)
    List<Transaction> findMatchCandidates(@Param("userId") UUID userId, @Param("accountId") UUID accountId,
            @Param("direction") TransactionDirection direction, @Param("amount") BigDecimal amount,
            @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("""
            select t from Transaction t where t.accountId in :accountIds and t.source = :source
            and t.deletedAt is null
            """)
    List<Transaction> findActiveBySource(@Param("accountIds") Collection<UUID> accountIds,
            @Param("source") TransactionSource source);
}
