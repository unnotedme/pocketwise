package com.pocketwise.household.service;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.household.entity.HouseholdMember;
import com.pocketwise.household.entity.HouseholdRole;
import com.pocketwise.household.repository.HouseholdMemberRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single place that answers "which household is this user in?" and "may this user see that
 * record?". Every module asks here instead of trusting a household id sent by a client.
 */
@Component
public class HouseholdAccess {

    public record Membership(UUID householdId, UUID userId, HouseholdRole role) {
        public boolean isOwner() {
            return role == HouseholdRole.OWNER;
        }
    }

    private final HouseholdMemberRepository members;

    public HouseholdAccess(HouseholdMemberRepository members) {
        this.members = members;
    }

    @Transactional(readOnly = true)
    public Optional<Membership> membership(UUID userId) {
        return members.findActiveByUser(userId)
                .map(m -> new Membership(m.getHouseholdId(), m.getUserId(), m.getRole()));
    }

    /** The user's household id, or null when they are not in one. */
    @Transactional(readOnly = true)
    public UUID householdIdOrNull(UUID userId) {
        return membership(userId).map(Membership::householdId).orElse(null);
    }

    @Transactional(readOnly = true)
    public Membership requireMembership(UUID userId) {
        return membership(userId).orElseThrow(() -> new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                "You're not in a household yet. Create one or accept an invitation first."));
    }

    @Transactional(readOnly = true)
    public List<UUID> memberIds(UUID householdId) {
        return members.findActiveByHousehold(householdId).stream().map(HouseholdMember::getUserId).toList();
    }

    /**
     * Resolves the household a new or edited record is shared with: null for PRIVATE, the user's own
     * household for SHARED (never a client-supplied id).
     */
    @Transactional(readOnly = true)
    public UUID householdForSharing(UUID userId, Ownership ownership) {
        if (ownership != Ownership.SHARED) {
            return null;
        }
        return membership(userId).map(Membership::householdId)
                .orElseThrow(() -> ApiException.validation("Join or create a household before sharing"));
    }

    /** Owner always; anyone else only for SHARED records of the household they're an active member of. */
    public static boolean canView(UUID viewerId, UUID viewerHouseholdId, UUID ownerId, UUID recordHouseholdId) {
        if (Objects.equals(viewerId, ownerId)) {
            return true;
        }
        return viewerHouseholdId != null && recordHouseholdId != null && viewerHouseholdId.equals(recordHouseholdId);
    }
}
