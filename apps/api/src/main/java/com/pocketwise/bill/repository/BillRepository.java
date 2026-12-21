package com.pocketwise.bill.repository;

import com.pocketwise.bill.entity.Bill;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillRepository extends JpaRepository<Bill, UUID> {

    @Query("select b from Bill b where b.ownerUserId = :userId and b.deletedAt is null order by b.status, lower(b.name)")
    List<Bill> findAllForOwner(@Param("userId") UUID userId);

    @Query("""
            select b from Bill b where b.ownerUserId = :userId and b.deletedAt is null
              and b.status = com.pocketwise.bill.entity.BillStatus.ACTIVE
            """)
    List<Bill> findGenerating(@Param("userId") UUID userId);

    @Query("""
            select b from Bill b where b.householdId = :householdId
              and b.ownership = com.pocketwise.common.ownership.Ownership.SHARED and b.deletedAt is null
            order by b.status, lower(b.name)
            """)
    List<Bill> findSharedInHousehold(@Param("householdId") UUID householdId);

    /** Active bills whose due dates the user's views need: their own, plus shared bills in their household. */
    @Query("""
            select b from Bill b where b.deletedAt is null and b.status = com.pocketwise.bill.entity.BillStatus.ACTIVE
              and (b.ownerUserId = :userId or (:householdId is not null and b.householdId = :householdId))
            """)
    List<Bill> findGeneratingVisible(@Param("userId") UUID userId, @Param("householdId") UUID householdId);

    @Query("select b from Bill b where b.id = :id and b.ownerUserId = :userId and b.deletedAt is null")
    Optional<Bill> findActive(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query("select b from Bill b where b.id in :ids")
    List<Bill> findAllByIdIncludingDeleted(@Param("ids") Collection<UUID> ids);
}
