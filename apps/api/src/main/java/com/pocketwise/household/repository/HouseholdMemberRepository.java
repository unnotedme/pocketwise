package com.pocketwise.household.repository;

import com.pocketwise.household.entity.HouseholdMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HouseholdMemberRepository extends JpaRepository<HouseholdMember, UUID> {

    @Query("""
            select m from HouseholdMember m
            where m.userId = :userId and m.status = com.pocketwise.household.entity.MemberStatus.ACTIVE
            """)
    Optional<HouseholdMember> findActiveByUser(@Param("userId") UUID userId);

    @Query("""
            select m from HouseholdMember m
            where m.householdId = :householdId and m.status = com.pocketwise.household.entity.MemberStatus.ACTIVE
            order by m.joinedAt, m.id
            """)
    List<HouseholdMember> findActiveByHousehold(@Param("householdId") UUID householdId);
}
