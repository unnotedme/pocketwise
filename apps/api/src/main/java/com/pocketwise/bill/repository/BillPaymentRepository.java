package com.pocketwise.bill.repository;

import com.pocketwise.bill.entity.BillPayment;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillPaymentRepository extends JpaRepository<BillPayment, UUID> {

    List<BillPayment> findByBillOccurrenceIdInOrderByPaidOnAscCreatedAtAsc(Collection<UUID> occurrenceIds);

    Optional<BillPayment> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    Optional<BillPayment> findByTransactionIdAndOwnerUserId(UUID transactionId, UUID ownerUserId);

    List<BillPayment> findByTransactionIdIn(Collection<UUID> transactionIds);

    @Query("select coalesce(sum(p.amount), 0) from BillPayment p where p.billOccurrenceId = :occurrenceId")
    BigDecimal totalPaid(@Param("occurrenceId") UUID occurrenceId);

    boolean existsByBillOccurrenceId(UUID occurrenceId);
}
