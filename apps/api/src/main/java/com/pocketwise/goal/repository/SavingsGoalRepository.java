package com.pocketwise.goal.repository;

import com.pocketwise.goal.entity.SavingsGoal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavingsGoalRepository extends JpaRepository<SavingsGoal, UUID> {

    @Query("select g from SavingsGoal g where g.ownerUserId = :userId and g.archivedAt is null order by g.createdAt")
    List<SavingsGoal> findPersonal(@Param("userId") UUID userId);

    @Query("select g from SavingsGoal g where g.householdId = :householdId and g.archivedAt is null order by g.createdAt")
    List<SavingsGoal> findHousehold(@Param("householdId") UUID householdId);

    @Query("select g from SavingsGoal g where g.id = :id and g.archivedAt is null")
    Optional<SavingsGoal> findActive(@Param("id") UUID id);
}
