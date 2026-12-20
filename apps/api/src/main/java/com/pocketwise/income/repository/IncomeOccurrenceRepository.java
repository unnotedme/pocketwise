package com.pocketwise.income.repository;

import com.pocketwise.income.entity.IncomeOccurrence;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncomeOccurrenceRepository extends JpaRepository<IncomeOccurrence, UUID> {

    @Query("""
            select o from IncomeOccurrence o
            where o.ownerUserId = :userId and o.expectedDate between :from and :to
            order by o.expectedDate, o.createdAt
            """)
    List<IncomeOccurrence> findInRange(@Param("userId") UUID userId, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    Optional<IncomeOccurrence> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    Optional<IncomeOccurrence> findByTransactionIdAndOwnerUserId(UUID transactionId, UUID ownerUserId);

    List<IncomeOccurrence> findByTransactionIdIn(Collection<UUID> transactionIds);

    @Query("""
            select o.expectedDate from IncomeOccurrence o
            where o.incomeSourceId = :sourceId and o.expectedDate >= :from
              and o.status <> com.pocketwise.income.entity.IncomeOccurrenceStatus.EXPECTED
            """)
    List<LocalDate> settledDatesFrom(@Param("sourceId") UUID sourceId, @Param("from") LocalDate from);

    /** Removes not-yet-settled occurrences from a date on, so they regenerate from the current schedule. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from IncomeOccurrence o
            where o.incomeSourceId = :sourceId and o.expectedDate >= :from
              and o.status = com.pocketwise.income.entity.IncomeOccurrenceStatus.EXPECTED
            """)
    int deleteExpectedFrom(@Param("sourceId") UUID sourceId, @Param("from") LocalDate from);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from IncomeOccurrence o
            where o.incomeSourceId = :sourceId
              and o.status <> com.pocketwise.income.entity.IncomeOccurrenceStatus.RECEIVED
            """)
    int deleteUnreceived(@Param("sourceId") UUID sourceId);
}
