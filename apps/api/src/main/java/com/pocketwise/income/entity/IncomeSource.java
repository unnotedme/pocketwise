package com.pocketwise.income.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.common.persistence.BaseEntity;
import com.pocketwise.recurrence.RecurrenceColumns;
import com.pocketwise.recurrence.RecurrenceRule;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "income_sources")
public class IncomeSource extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private IncomeType type;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "amount_basis", nullable = false, length = 5)
    private AmountBasis amountBasis = AmountBasis.NET;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Embedded
    private RecurrenceColumns recurrence;

    @Column(nullable = false)
    private boolean active = true;

    @Column(length = 1000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Ownership ownership = Ownership.PRIVATE;

    /** Set exactly when SHARED; always the owner's own household (resolved server-side). */
    @Column(name = "household_id")
    private UUID householdId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected IncomeSource() {}

    public IncomeSource(UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public void apply(String name, IncomeType type, BigDecimal amount, String currency, AmountBasis basis,
            UUID accountId, UUID categoryId, RecurrenceRule rule, boolean active, String notes) {
        this.name = name.strip();
        this.type = type;
        this.amount = MoneyMath.normalize(amount);
        this.currency = currency;
        this.amountBasis = basis;
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.recurrence = RecurrenceColumns.from(rule);
        this.active = active;
        this.notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    public void softDelete(Instant at) {
        this.deletedAt = at;
    }

    public RecurrenceRule rule() {
        return recurrence.toRule();
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getName() {
        return name;
    }

    public IncomeType getType() {
        return type;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public AmountBasis getAmountBasis() {
        return amountBasis;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public boolean isActive() {
        return active;
    }

    public String getNotes() {
        return notes;
    }

    /** {@code householdId} must come from {@code HouseholdAccess.householdForSharing}. */
    public void share(Ownership ownership, UUID householdId) {
        this.ownership = ownership;
        this.householdId = ownership == Ownership.SHARED ? householdId : null;
    }

    public Ownership getOwnership() {
        return ownership;
    }

    public UUID getHouseholdId() {
        return householdId;
    }
}
