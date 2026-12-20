package com.pocketwise.user.entity;

import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.persistence.BaseEntity;
import com.pocketwise.common.time.TimeZones;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;

@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false, length = 320)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "default_currency", nullable = false, length = 3)
    private String defaultCurrency = Currencies.DEFAULT;

    @Column(nullable = false, length = 64)
    private String timezone = TimeZones.DEFAULT;

    @Column(nullable = false, length = 16)
    private String locale = "en-CA";

    @Enumerated(EnumType.STRING)
    @Column(name = "budgeting_mode", nullable = false, length = 30)
    private BudgetingMode budgetingMode = BudgetingMode.PERSONAL;

    @Column(name = "onboarding_completed_at")
    private Instant onboardingCompletedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected User() {}

    public User(String email, String passwordHash, String displayName) {
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.displayName = displayName.strip();
    }

    public static String normalizeEmail(String email) {
        return email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public ZoneId zoneId() {
        return ZoneId.of(timezone);
    }

    public void markEmailVerified(Instant at) {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = at;
        }
    }

    public void changePasswordHash(String newHash) {
        this.passwordHash = newHash;
    }

    public void updateDisplayName(String name) { this.displayName = name.strip(); }
    public void updateDefaultCurrency(String currency) { this.defaultCurrency = currency; }
    public void updateTimezone(String zone) { this.timezone = zone; }
    public void updateLocale(String locale) { this.locale = locale; }
    public void updateBudgetingMode(BudgetingMode mode) { this.budgetingMode = mode; }

    public void completeOnboarding(Instant at) {
        if (onboardingCompletedAt == null) {
            onboardingCompletedAt = at;
        }
    }

    /** Anonymizes personal data; the row is kept so foreign keys (audit, shared records) stay valid. */
    public void anonymizeAndDelete(Instant at) {
        this.email = "deleted+" + getId() + "@invalid.pocketwise";
        this.displayName = "Deleted user";
        this.passwordHash = null;
        this.status = UserStatus.DELETED;
        this.deletedAt = at;
    }

    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getDisplayName() { return displayName; }
    public Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public String getDefaultCurrency() { return defaultCurrency; }
    public String getTimezone() { return timezone; }
    public String getLocale() { return locale; }
    public BudgetingMode getBudgetingMode() { return budgetingMode; }
    public Instant getOnboardingCompletedAt() { return onboardingCompletedAt; }
    public UserStatus getStatus() { return status; }
    public Instant getDeletedAt() { return deletedAt; }
}
