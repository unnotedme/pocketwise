package com.pocketwise.budget.repository;

import com.pocketwise.budget.entity.Budget;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BudgetRepository extends JpaRepository<Budget, UUID> {

    @Query("select b from Budget b where b.ownerUserId = :userId and b.archivedAt is null order by b.createdAt")
    List<Budget> findPersonal(@Param("userId") UUID userId);

    @Query("select b from Budget b where b.householdId = :householdId and b.archivedAt is null order by b.createdAt")
    List<Budget> findHousehold(@Param("householdId") UUID householdId);

    @Query("select b from Budget b where b.id = :id and b.archivedAt is null")
    Optional<Budget> findActive(@Param("id") UUID id);
}
