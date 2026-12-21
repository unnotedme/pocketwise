package com.pocketwise.auth.service;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.FinancialDataEraser;
import com.pocketwise.user.service.UserService;
import java.time.Clock;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Credential-sensitive account operations that require re-entering the current password. */
@Service
public class AccountService {

    private final UserRepository users;
    private final UserService userService;
    private final SessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final FinancialDataEraser financialData;
    private final com.pocketwise.household.service.HouseholdService households;
    private final com.pocketwise.bank.service.BankConnectionService bankConnections;
    private final Clock clock;

    public AccountService(UserRepository users, UserService userService, SessionService sessions,
            PasswordEncoder passwordEncoder, AuditService audit, FinancialDataEraser financialData,
            com.pocketwise.household.service.HouseholdService households,
            com.pocketwise.bank.service.BankConnectionService bankConnections, Clock clock) {
        this.households = households;
        this.bankConnections = bankConnections;
        this.users = users;
        this.userService = userService;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
        this.financialData = financialData;
        this.clock = clock;
    }

    /** Changes the password, signs out every other session and returns a fresh session for this device. */
    @Transactional
    public Session changePassword(UUID userId, String currentPassword, String newPassword, String userAgent, String ip) {
        User user = userService.requireActive(userId);
        verifyPassword(user, currentPassword);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        users.save(user);
        sessions.revokeAll(userId);
        audit.record(AuditAction.PASSWORD_CHANGED, userId, ip);
        return sessions.startSession(user, userAgent);
    }

    /**
     * Deletes the account: revokes all sessions, hard-deletes private financial records and anonymizes
     * personal data, all in one transaction. The audit trail keeps only the actor reference.
     */
    @Transactional
    public void deleteAccount(UUID userId, String password, String confirmation, String ip) {
        User user = userService.requireActive(userId);
        if (user.getPasswordHash() != null) {
            verifyPassword(user, password == null ? "" : password);
        } else if (!"DELETE".equals(confirmation)) {
            throw ApiException.validation("Type DELETE to confirm");
        }
        sessions.revokeAll(userId);
        households.leaveOnAccountDeletion(userId);
        bankConnections.revokeAllForAccountDeletion(userId);
        financialData.eraseAll(userId);
        user.anonymizeAndDelete(clock.instant());
        users.save(user);
        audit.record(AuditAction.ACCOUNT_DELETED, userId, ip);
    }

    private void verifyPassword(User user, String password) {
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "Your current password is incorrect");
        }
    }
}
