package com.pocketwise.bill.repository;

import com.pocketwise.bill.entity.BillOccurrence;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillOccurrenceRepository extends JpaRepository<BillOccurrence, UUID> {

    @Query("""
            select o from BillOccurrence o
            where o.ownerUserId = :userId and o.dueDate between :from and :to
            order by o.dueDate, o.createdAt
            """)
    List<BillOccurrence> findInRange(@Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    Optional<BillOccurrence> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    @Query("""
            select o.dueDate from BillOccurrence o
            where o.billId = :billId and o.dueDate >= :from
              and o.status <> com.pocketwise.bill.entity.BillOccurrenceStatus.UPCOMING
            """)
    List<LocalDate> settledDatesFrom(@Param("billId") UUID billId, @Param("from") LocalDate from);

    /** Unpaid, unskipped occurrences with no payments from a date on; they regenerate from the current schedule. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from BillOccurrence o
            where o.billId = :billId and o.dueDate >= :from
              and o.status = com.pocketwise.bill.entity.BillOccurrenceStatus.UPCOMING
              and not exists (select 1 from BillPayment p where p.billOccurrenceId = o.id)
            """)
    int deleteOpenFrom(@Param("billId") UUID billId, @Param("from") LocalDate from);
}
