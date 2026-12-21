package com.pocketwise.income.repository;

import com.pocketwise.income.entity.IncomeSource;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncomeSourceRepository extends JpaRepository<IncomeSource, UUID> {

    @Query("select s from IncomeSource s where s.ownerUserId = :userId and s.deletedAt is null order by s.active desc, lower(s.name)")
    List<IncomeSource> findAllForOwner(@Param("userId") UUID userId);

    @Query("select s from IncomeSource s where s.ownerUserId = :userId and s.deletedAt is null and s.active = true")
    List<IncomeSource> findGenerating(@Param("userId") UUID userId);

    @Query("select s from IncomeSource s where s.id = :id and s.ownerUserId = :userId and s.deletedAt is null")
    Optional<IncomeSource> findActive(@Param("id") UUID id, @Param("userId") UUID userId);

    /** Active income sources members chose to share with the household. */
    @Query("""
            select s from IncomeSource s where s.householdId = :householdId and s.deletedAt is null and s.active = true
              and s.ownership = com.pocketwise.common.ownership.Ownership.SHARED
            """)
    List<IncomeSource> findSharedInHousehold(@Param("householdId") UUID householdId);

    @Query("select s from IncomeSource s where s.id in :ids")
    List<IncomeSource> findAllByIdIncludingDeleted(@Param("ids") Collection<UUID> ids);
}
