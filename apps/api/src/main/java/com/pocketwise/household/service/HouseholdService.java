package com.pocketwise.household.service;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.web.LogSanitizer;
import com.pocketwise.household.dto.HouseholdDtos.HouseholdResponse;
import com.pocketwise.household.dto.HouseholdDtos.MemberResponse;
import com.pocketwise.household.dto.HouseholdDtos.MyHouseholdResponse;
import com.pocketwise.household.dto.HouseholdDtos.ReceivedInvitationResponse;
import com.pocketwise.household.dto.HouseholdDtos.SentInvitationResponse;
import com.pocketwise.household.entity.Household;
import com.pocketwise.household.entity.HouseholdInvitation;
import com.pocketwise.household.entity.HouseholdMember;
import com.pocketwise.household.entity.HouseholdRole;
import com.pocketwise.household.entity.InvitationStatus;
import com.pocketwise.household.entity.MemberStatus;
import com.pocketwise.household.repository.HouseholdInvitationRepository;
import com.pocketwise.household.repository.HouseholdMemberRepository;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.UserService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Households, membership and invitations. Leaving never takes anyone's data: the leaver's shared
 * records become private to them again, and the others stop seeing them (decision D13).
 */
@Service
public class HouseholdService {

    public static final int MAX_MEMBERS = 8;
    public static final Duration INVITATION_TTL = Duration.ofDays(14);

    private final HouseholdRepository households;
    private final HouseholdMemberRepository members;
    private final HouseholdInvitationRepository invitations;
    private final UserRepository userRepository;
    private final UserService users;
    private final HouseholdEmails emails;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public HouseholdService(HouseholdRepository households, HouseholdMemberRepository members,
            HouseholdInvitationRepository invitations, UserRepository userRepository, UserService users,
            HouseholdEmails emails, AuditService audit, JdbcTemplate jdbc, Clock clock) {
        this.households = households;
        this.members = members;
        this.invitations = invitations;
        this.userRepository = userRepository;
        this.users = users;
        this.emails = emails;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    // ---- Reading ---------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public MyHouseholdResponse mine(UUID userId) {
        User user = users.requireActive(userId);
        HouseholdResponse household = members.findActiveByUser(userId).map(m -> toResponse(m, userId)).orElse(null);
        List<ReceivedInvitationResponse> received = List.of();
        if (user.isEmailVerified()) {
            List<HouseholdInvitation> open = invitations.findOpenForEmail(user.getEmail(), clock.instant());
            Map<UUID, Household> byId = households.findAllById(open.stream().map(HouseholdInvitation::getHouseholdId)
                    .collect(Collectors.toSet())).stream().collect(Collectors.toMap(Household::getId, Function.identity()));
            Map<UUID, String> names = displayNames(open.stream().map(HouseholdInvitation::getInvitedByUserId).toList());
            received = open.stream().filter(i -> byId.containsKey(i.getHouseholdId())
                            && byId.get(i.getHouseholdId()).getDeletedAt() == null)
                    .map(i -> new ReceivedInvitationResponse(i.getId(), i.getHouseholdId(),
                            byId.get(i.getHouseholdId()).getName(), names.getOrDefault(i.getInvitedByUserId(), "Someone"),
                            i.getExpiresAt()))
                    .toList();
        }
        return new MyHouseholdResponse(household, received, user.isEmailVerified());
    }

    private HouseholdResponse toResponse(HouseholdMember me, UUID userId) {
        Household h = households.findById(me.getHouseholdId()).orElseThrow();
        List<HouseholdMember> active = members.findActiveByHousehold(h.getId());
        Map<UUID, User> people = userRepository.findAllById(active.stream().map(HouseholdMember::getUserId).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        List<MemberResponse> memberList = active.stream().map(m -> {
            User u = people.get(m.getUserId());
            return new MemberResponse(m.getUserId(), u.getDisplayName(), u.getEmail(), m.getRole(), m.getJoinedAt(),
                    m.getUserId().equals(userId));
        }).toList();
        List<HouseholdInvitation> open = invitations.findOpenForHousehold(h.getId(), clock.instant());
        Map<UUID, String> inviterNames = displayNames(open.stream().map(HouseholdInvitation::getInvitedByUserId).toList());
        List<SentInvitationResponse> sent = open.stream().map(i -> new SentInvitationResponse(i.getId(), i.getEmail(),
                inviterNames.getOrDefault(i.getInvitedByUserId(), "A former member"), i.getCreatedAt(), i.getExpiresAt()))
                .toList();
        return new HouseholdResponse(h.getId(), h.getName(), h.getCurrency(), me.getRole(), memberList, sent,
                h.getCreatedAt());
    }

    private Map<UUID, String> displayNames(Collection<UUID> ids) {
        Set<UUID> set = new HashSet<>(ids);
        set.remove(null);
        return set.isEmpty() ? Map.of() : userRepository.findAllById(set).stream()
                .filter(User::isActive).collect(Collectors.toMap(User::getId, User::getDisplayName));
    }

    // ---- Creating and settings -------------------------------------------------------------------

    @Transactional
    public MyHouseholdResponse create(UUID userId, String name, String ip) {
        User user = requireVerified(userId, "Confirm your email address before creating a household.");
        if (members.findActiveByUser(userId).isPresent()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "You're already in a household.");
        }
        Household h = households.save(new Household(name, user.getDefaultCurrency(), userId));
        join(h.getId(), userId, HouseholdRole.OWNER);
        audit.record(AuditAction.HOUSEHOLD_CREATED, userId, "household", h.getId(), Map.of(), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse rename(UUID userId, String name, String ip) {
        HouseholdMember me = requireOwner(userId);
        households.findById(me.getHouseholdId()).orElseThrow().rename(name);
        audit.record(AuditAction.HOUSEHOLD_UPDATED, userId, "household", me.getHouseholdId(), Map.of("fields", "name"), ip);
        return mine(userId);
    }

    // ---- Invitations -----------------------------------------------------------------------------

    @Transactional
    public MyHouseholdResponse invite(UUID userId, String rawEmail, String ip) {
        User inviter = requireVerified(userId, "Confirm your email address before inviting anyone.");
        HouseholdMember me = requireOwner(userId);
        String email = User.normalizeEmail(rawEmail);
        if (email.equals(inviter.getEmail())) {
            throw ApiException.validation("You're already in this household");
        }
        UUID householdId = me.getHouseholdId();
        List<HouseholdMember> active = members.findActiveByHousehold(householdId);
        boolean alreadyMember = userRepository.findActiveByEmail(email)
                .map(u -> active.stream().anyMatch(m -> m.getUserId().equals(u.getId()))).orElse(false);
        if (alreadyMember) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "That person is already a member");
        }
        Instant now = clock.instant();
        // Re-inviting: an expired pending row is closed so a fresh one can be created; an open one is kept.
        var existing = invitations.findPending(householdId, email);
        if (existing.isPresent()) {
            if (existing.get().isOpen(now)) {
                return mine(userId);
            }
            existing.get().respond(InvitationStatus.REVOKED, now);
            invitations.flush();
        }
        if (active.size() + invitations.findOpenForHousehold(householdId, now).size() >= MAX_MEMBERS) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "A household can have up to " + MAX_MEMBERS + " members, including pending invitations.");
        }
        HouseholdInvitation invitation = invitations.save(
                new HouseholdInvitation(householdId, email, userId, now.plus(INVITATION_TTL)));
        Household h = households.findById(householdId).orElseThrow();
        emails.sendInvitation(email, inviter.getDisplayName(), h.getName());
        audit.record(AuditAction.HOUSEHOLD_INVITATION_SENT, userId, "household_invitation", invitation.getId(),
                Map.of("email", LogSanitizer.maskEmail(email)), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse revokeInvitation(UUID userId, UUID invitationId, String ip) {
        HouseholdMember me = requireOwner(userId);
        HouseholdInvitation i = invitations.findById(invitationId)
                .filter(x -> x.getHouseholdId().equals(me.getHouseholdId()) && x.isOpen(clock.instant()))
                .orElseThrow(ApiException::notFound);
        i.respond(InvitationStatus.REVOKED, clock.instant());
        audit.record(AuditAction.HOUSEHOLD_INVITATION_REVOKED, userId, "household_invitation", i.getId(), Map.of(), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse accept(UUID userId, UUID invitationId, String ip) {
        User user = requireVerified(userId, "Confirm your email address before joining a household.");
        HouseholdInvitation i = requireReceived(user, invitationId);
        if (members.findActiveByUser(userId).isPresent()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "You're already in a household. Leave it before joining another.");
        }
        Household h = households.findById(i.getHouseholdId()).filter(x -> x.getDeletedAt() == null)
                .orElseThrow(ApiException::notFound);
        if (members.findActiveByHousehold(h.getId()).size() >= MAX_MEMBERS) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "This household is full.");
        }
        join(h.getId(), userId, HouseholdRole.MEMBER);
        i.respond(InvitationStatus.ACCEPTED, clock.instant());
        audit.record(AuditAction.HOUSEHOLD_INVITATION_ACCEPTED, userId, "household", h.getId(), Map.of(), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse decline(UUID userId, UUID invitationId, String ip) {
        User user = users.requireActive(userId);
        if (!user.isEmailVerified()) {
            throw ApiException.notFound();
        }
        HouseholdInvitation i = requireReceived(user, invitationId);
        i.respond(InvitationStatus.DECLINED, clock.instant());
        audit.record(AuditAction.HOUSEHOLD_INVITATION_DECLINED, userId, "household_invitation", i.getId(), Map.of(), ip);
        return mine(userId);
    }

    private HouseholdInvitation requireReceived(User user, UUID invitationId) {
        return invitations.findById(invitationId)
                .filter(i -> i.getEmail().equals(user.getEmail()) && i.isOpen(clock.instant()))
                .orElseThrow(ApiException::notFound);
    }

    // ---- Membership changes ----------------------------------------------------------------------

    @Transactional
    public MyHouseholdResponse leave(UUID userId, String ip) {
        users.requireActive(userId);
        HouseholdMember me = members.findActiveByUser(userId).orElseThrow(ApiException::notFound);
        end(me, MemberStatus.LEFT);
        audit.record(AuditAction.HOUSEHOLD_MEMBER_LEFT, userId, "household", me.getHouseholdId(), Map.of(), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse removeMember(UUID userId, UUID memberUserId, String ip) {
        HouseholdMember me = requireOwner(userId);
        if (memberUserId.equals(userId)) {
            throw ApiException.validation("To leave the household yourself, use Leave household");
        }
        HouseholdMember target = members.findActiveByUser(memberUserId)
                .filter(m -> m.getHouseholdId().equals(me.getHouseholdId())).orElseThrow(ApiException::notFound);
        end(target, MemberStatus.REMOVED);
        audit.record(AuditAction.HOUSEHOLD_MEMBER_REMOVED, userId, "household", me.getHouseholdId(),
                Map.of("memberUserId", memberUserId.toString()), ip);
        return mine(userId);
    }

    @Transactional
    public MyHouseholdResponse setRole(UUID userId, UUID memberUserId, HouseholdRole role, String ip) {
        HouseholdMember me = requireOwner(userId);
        HouseholdMember target = members.findActiveByUser(memberUserId)
                .filter(m -> m.getHouseholdId().equals(me.getHouseholdId())).orElseThrow(ApiException::notFound);
        if (role == HouseholdRole.MEMBER && target.isOwner()
                && members.findActiveByHousehold(me.getHouseholdId()).stream().filter(HouseholdMember::isOwner).count() == 1) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "A household needs at least one owner. Make someone else an owner first.");
        }
        target.setRole(role);
        audit.record(AuditAction.HOUSEHOLD_ROLE_CHANGED, userId, "household", me.getHouseholdId(),
                Map.of("memberUserId", memberUserId.toString(), "role", role.name()), ip);
        return mine(userId);
    }

    /** Owner ends the household for everyone. Shared records return to their owners; household plans are archived. */
    @Transactional
    public MyHouseholdResponse dissolve(UUID userId, String ip) {
        HouseholdMember me = requireOwner(userId);
        UUID householdId = me.getHouseholdId();
        for (HouseholdMember m : members.findActiveByHousehold(householdId)) {
            m.end(m.getUserId().equals(userId) ? MemberStatus.LEFT : MemberStatus.REMOVED, clock.instant());
            detach(m.getUserId(), householdId);
        }
        members.flush();
        close(householdId);
        audit.record(AuditAction.HOUSEHOLD_DELETED, userId, "household", householdId, Map.of(), ip);
        return mine(userId);
    }

    /** Called while deleting an account: the user leaves first, so no one keeps seeing their data. */
    @Transactional
    public void leaveOnAccountDeletion(UUID userId) {
        members.findActiveByUser(userId).ifPresent(m -> end(m, MemberStatus.LEFT));
    }

    private void end(HouseholdMember member, MemberStatus how) {
        UUID householdId = member.getHouseholdId();
        member.end(how, clock.instant());
        members.flush();
        detach(member.getUserId(), householdId);
        List<HouseholdMember> remaining = members.findActiveByHousehold(householdId);
        if (remaining.isEmpty()) {
            close(householdId);
        } else if (remaining.stream().noneMatch(HouseholdMember::isOwner)) {
            // Longest-standing member inherits ownership so the household stays manageable.
            remaining.getFirst().setRole(HouseholdRole.OWNER);
        }
    }

    /** The user's shared records go back to private; bills they were responsible for fall back to the bill's owner. */
    private void detach(UUID userId, UUID householdId) {
        jdbc.update("""
                UPDATE transactions SET ownership = 'PRIVATE', household_id = NULL, updated_at = now()
                WHERE owner_user_id = ? AND household_id = ?""", userId, householdId);
        jdbc.update("""
                UPDATE bills SET ownership = 'PRIVATE', household_id = NULL, responsible_user_id = NULL, updated_at = now()
                WHERE owner_user_id = ? AND household_id = ?""", userId, householdId);
        jdbc.update("""
                UPDATE bills SET responsible_user_id = NULL, updated_at = now()
                WHERE household_id = ? AND responsible_user_id = ?""", householdId, userId);
        jdbc.update("""
                UPDATE income_sources SET ownership = 'PRIVATE', household_id = NULL, updated_at = now()
                WHERE owner_user_id = ? AND household_id = ?""", userId, householdId);
    }

    private void close(UUID householdId) {
        Instant now = clock.instant();
        households.findById(householdId).ifPresent(h -> h.delete(now));
        invitations.revokeAllPending(householdId, now);
        jdbc.update("UPDATE budgets SET archived_at = now() WHERE household_id = ? AND archived_at IS NULL", householdId);
        jdbc.update("UPDATE savings_goals SET archived_at = now() WHERE household_id = ? AND archived_at IS NULL",
                householdId);
    }

    private void join(UUID householdId, UUID userId, HouseholdRole role) {
        try {
            members.saveAndFlush(new HouseholdMember(householdId, userId, role, clock.instant()));
        } catch (DataIntegrityViolationException raced) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "You're already in a household.");
        }
    }

    private HouseholdMember requireOwner(UUID userId) {
        users.requireActive(userId);
        HouseholdMember me = members.findActiveByUser(userId).orElseThrow(ApiException::notFound);
        if (!me.isOwner()) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only a household owner can do that");
        }
        return me;
    }

    private User requireVerified(UUID userId, String message) {
        User user = users.requireActive(userId);
        if (!user.isEmailVerified()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, message);
        }
        return user;
    }
}
