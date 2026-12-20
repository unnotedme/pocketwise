package com.pocketwise.user.service;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.time.TimeZones;
import com.pocketwise.user.dto.ConsentRequest;
import com.pocketwise.user.dto.ConsentResponse;
import com.pocketwise.user.dto.UpdateProfileRequest;
import com.pocketwise.user.entity.ConsentType;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.entity.UserConsent;
import com.pocketwise.user.repository.UserConsentRepository;
import com.pocketwise.user.repository.UserRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;
    private final UserConsentRepository consents;
    private final AuditService audit;
    private final Clock clock;

    public UserService(UserRepository users, UserConsentRepository consents, AuditService audit, Clock clock) {
        this.users = users;
        this.consents = consents;
        this.audit = audit;
        this.clock = clock;
    }

    /** Loads an active user or fails with 401 (token belongs to a deleted/unknown account). */
    @Transactional(readOnly = true)
    public User requireActive(UUID userId) {
        return users.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED));
    }

    @Transactional(readOnly = true)
    public User requireActiveOr(UUID userId, java.util.function.Supplier<ApiException> error) {
        return users.findById(userId).filter(User::isActive).orElseThrow(error);
    }

    @Transactional
    public User updateProfile(UUID userId, UpdateProfileRequest request, String ip) {
        User user = requireActive(userId);
        List<String> changed = new ArrayList<>();
        if (request.displayName() != null) {
            if (request.displayName().isBlank()) {
                throw ApiException.validation("Display name cannot be blank");
            }
            user.updateDisplayName(request.displayName());
            changed.add("displayName");
        }
        if (request.defaultCurrency() != null) {
            if (!Currencies.isSupported(request.defaultCurrency())) {
                throw ApiException.validation("Currency is not supported yet");
            }
            user.updateDefaultCurrency(request.defaultCurrency());
            changed.add("defaultCurrency");
        }
        if (request.timezone() != null) {
            if (!TimeZones.isValid(request.timezone())) {
                throw ApiException.validation("Unknown timezone");
            }
            user.updateTimezone(request.timezone());
            changed.add("timezone");
        }
        if (request.locale() != null) {
            user.updateLocale(request.locale());
            changed.add("locale");
        }
        if (request.budgetingMode() != null) {
            user.updateBudgetingMode(request.budgetingMode());
            changed.add("budgetingMode");
        }
        users.save(user);
        if (!changed.isEmpty()) {
            audit.record(AuditAction.PROFILE_UPDATED, userId, "user", userId, Map.of("fields", String.join(",", changed)), ip);
        }
        return user;
    }

    @Transactional
    public User completeOnboarding(UUID userId) {
        User user = requireActive(userId);
        user.completeOnboarding(clock.instant());
        return users.save(user);
    }

    @Transactional
    public void recordConsent(UUID userId, ConsentType type, boolean granted, String version, String ipHash) {
        consents.save(new UserConsent(userId, type, version, granted, clock.instant(), ipHash));
    }

    @Transactional
    public List<ConsentResponse> recordConsent(UUID userId, ConsentRequest request, String ip) {
        requireActive(userId);
        recordConsent(userId, request.type(), request.granted(), request.version(), null);
        audit.record(AuditAction.CONSENT_RECORDED, userId, "user", userId,
                Map.of("type", request.type().name(), "granted", request.granted().toString()), ip);
        return currentConsents(userId);
    }

    @Transactional(readOnly = true)
    public List<ConsentResponse> currentConsents(UUID userId) {
        Set<ConsentType> seen = EnumSet.noneOf(ConsentType.class);
        List<ConsentResponse> result = new ArrayList<>();
        for (UserConsent c : consents.findByUserIdOrderByRecordedAtDesc(userId)) {
            if (seen.add(c.getConsentType())) {
                result.add(ConsentResponse.from(c));
            }
        }
        return result;
    }
}
