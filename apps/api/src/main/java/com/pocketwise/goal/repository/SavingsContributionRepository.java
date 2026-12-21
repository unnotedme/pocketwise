package com.pocketwise.goal.repository;

import com.pocketwise.goal.entity.SavingsContribution;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SavingsContributionRepository extends JpaRepository<SavingsContribution, UUID> {

    List<SavingsContribution> findByGoalIdInOrderByContributedOnDescCreatedAtDesc(Collection<UUID> goalIds);

    @Query("select coalesce(sum(c.amount), 0) from SavingsContribution c where c.goalId = :goalId")
    BigDecimal totalFor(@Param("goalId") UUID goalId);

    @Query("""
            select coalesce(sum(c.amount), 0) from SavingsContribution c
            where c.goalId = :goalId and c.userId = :userId and c.contributedOn between :from and :to
            """)
    BigDecimal totalByUserBetween(@Param("goalId") UUID goalId, @Param("userId") UUID userId,
            @Param("from") LocalDate from, @Param("to") LocalDate to);
}
