package com.pocketwise.account.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A manually tracked account. The current balance is derived (see {@code FinancialAccountRepository#balances}):
 * the balance the user stated at {@link #balanceRecordedAt} plus every transaction entered after it.
 */
@Entity
@Table(name = "financial_accounts")
public class FinancialAccount extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AccountType type;

    @Column(nullable = false, length = 3, updatable = false)
    private String currency;

    @Column(name = "institution_name", length = 80)
    private String institutionName;

    @Column(length = 4)
    private String mask;

    @Column(name = "opening_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal openingBalance;

    @Column(name = "opening_date", nullable = false)
    private LocalDate openingDate;

    @Column(name = "balance_recorded_at", nullable = false)
    private Instant balanceRecordedAt;

    @Column(name = "include_in_available", nullable = false)
    private boolean includeInAvailable;

    @Column(name = "archived_at")
    private Instant archivedAt;

    /** Set while the account is linked to a bank connection; its balance then comes from the bank. */
    @Column(name = "connection_id")
    private UUID connectionId;

    @Column(name = "provider_account_id", length = 100)
    private String providerAccountId;

    @Column(name = "available_balance", precision = 19, scale = 2)
    private BigDecimal availableBalance;

    protected FinancialAccount() {}

    public FinancialAccount(UUID ownerUserId, String name, AccountType type, String currency) {
        this.ownerUserId = ownerUserId;
        this.name = name.strip();
        this.type = type;
        this.currency = currency;
        this.includeInAvailable = type.includeInAvailableByDefault();
    }

    /** Declares "the balance is {@code balance} right now"; later transactions adjust from here. */
    public void setBalance(BigDecimal balance, LocalDate today, Instant now) {
        this.openingBalance = MoneyMath.normalize(balance);
        this.openingDate = today;
        this.balanceRecordedAt = now;
    }

    /** Links this account to a provider account (new linked accounts only). */
    public void link(UUID connectionId, String providerAccountId) {
        this.connectionId = connectionId;
        this.providerAccountId = providerAccountId;
    }

    /** The bank's balance as of a sync. Imported transactions never adjust it (the bank already counted them). */
    public void bankBalance(BigDecimal current, BigDecimal available, LocalDate today, Instant now) {
        setBalance(current, today, now);
        this.availableBalance = available == null ? null : MoneyMath.normalize(available);
    }

    /** Disconnected: the account stays as a manual account, starting from the last balance the bank reported. */
    public void unlink() {
        this.connectionId = null;
        this.providerAccountId = null;
        this.availableBalance = null;
    }

    public boolean isLinked() {
        return connectionId != null;
    }

    public UUID getConnectionId() {
        return connectionId;
    }

    public String getProviderAccountId() {
        return providerAccountId;
    }

    public BigDecimal getAvailableBalance() {
        return availableBalance;
    }

    public void rename(String name) {
        this.name = name.strip();
    }

    public void setType(AccountType type) {
        this.type = type;
    }

    public void setInstitution(String institutionName, String mask) {
        this.institutionName = institutionName == null || institutionName.isBlank() ? null : institutionName.strip();
        this.mask = mask == null || mask.isBlank() ? null : mask;
    }

    public void setIncludeInAvailable(boolean includeInAvailable) {
        this.includeInAvailable = includeInAvailable;
    }

    public void archive(Instant at) {
        this.archivedAt = at;
    }

    public void unarchive() {
        this.archivedAt = null;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getName() {
        return name;
    }

    public AccountType getType() {
        return type;
    }

    public String getCurrency() {
        return currency;
    }

    public String getInstitutionName() {
        return institutionName;
    }

    public String getMask() {
        return mask;
    }

    public BigDecimal getOpeningBalance() {
        return openingBalance;
    }

    public Instant getBalanceRecordedAt() {
        return balanceRecordedAt;
    }

    public boolean isIncludeInAvailable() {
        return includeInAvailable;
    }
}
