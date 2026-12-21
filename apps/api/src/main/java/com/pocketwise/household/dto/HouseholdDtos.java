package com.pocketwise.household.dto;

import com.pocketwise.household.entity.HouseholdRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for households. */
public final class HouseholdDtos {

    private HouseholdDtos() {}

    public record HouseholdNameRequest(@NotBlank @Size(max = 80) String name) {}

    public record InviteRequest(@NotBlank @Email @Size(max = 320) String email) {}

    public record RoleRequest(@NotNull HouseholdRole role) {}

    public record MemberResponse(UUID userId, String displayName, String email, HouseholdRole role, Instant joinedAt,
            boolean me) {}

    public record SentInvitationResponse(UUID id, String email, String invitedByName, Instant createdAt,
            Instant expiresAt) {}

    public record HouseholdResponse(UUID id, String name, String currency, HouseholdRole myRole,
            List<MemberResponse> members, List<SentInvitationResponse> pendingInvitations, Instant createdAt) {}

    public record ReceivedInvitationResponse(UUID id, UUID householdId, String householdName, String invitedByName,
            Instant expiresAt) {}

    /**
     * {@code household} is null when the user isn't in one. Received invitations are listed only once
     * the user's email is verified ({@code emailVerified}), since they're matched by email address.
     */
    public record MyHouseholdResponse(HouseholdResponse household, List<ReceivedInvitationResponse> invitations,
            boolean emailVerified) {}
}
