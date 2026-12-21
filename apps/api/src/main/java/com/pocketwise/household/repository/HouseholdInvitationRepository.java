package com.pocketwise.household.repository;

import com.pocketwise.household.entity.HouseholdInvitation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HouseholdInvitationRepository extends JpaRepository<HouseholdInvitation, UUID> {

    @Query("""
            select i from HouseholdInvitation i
            where i.householdId = :householdId and i.status = com.pocketwise.household.entity.InvitationStatus.PENDING
              and i.expiresAt > :now
            order by i.createdAt
            """)
    List<HouseholdInvitation> findOpenForHousehold(@Param("householdId") UUID householdId, @Param("now") Instant now);

    @Query("""
            select i from HouseholdInvitation i
            where i.email = :email and i.status = com.pocketwise.household.entity.InvitationStatus.PENDING
              and i.expiresAt > :now
            order by i.createdAt
            """)
    List<HouseholdInvitation> findOpenForEmail(@Param("email") String email, @Param("now") Instant now);

    @Query("""
            select i from HouseholdInvitation i
            where i.householdId = :householdId and i.email = :email
              and i.status = com.pocketwise.household.entity.InvitationStatus.PENDING
            """)
    Optional<HouseholdInvitation> findPending(@Param("householdId") UUID householdId, @Param("email") String email);

    /** Pending invitations die with the household. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update HouseholdInvitation i set i.status = com.pocketwise.household.entity.InvitationStatus.REVOKED,
              i.respondedAt = :now
            where i.householdId = :householdId and i.status = com.pocketwise.household.entity.InvitationStatus.PENDING
            """)
    int revokeAllPending(@Param("householdId") UUID householdId, @Param("now") Instant now);
}
