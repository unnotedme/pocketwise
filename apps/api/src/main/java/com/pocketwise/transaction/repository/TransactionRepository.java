package com.pocketwise.transaction.repository;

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
}
