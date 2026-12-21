package com.pocketwise.bill.entity;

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
@Table(name = "bills")
public class Bill extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "account_id")
    private UUID accountId;

    @Embedded
    private RecurrenceColumns recurrence;

    @Column(nullable = false)
    private boolean autopay;

    @Column(name = "reminder_days_before", nullable = false)
    private short reminderDaysBefore = 3;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private BillStatus status = BillStatus.ACTIVE;

    @Column(length = 1000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Ownership ownership = Ownership.PRIVATE;

    /** Set exactly when SHARED; always the owner's own household (resolved server-side). */
    @Column(name = "household_id")
    private UUID householdId;

    /** Who is expected to pay a shared bill; null means the bill's owner. */
    @Column(name = "responsible_user_id")
    private UUID responsibleUserId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Bill() {}

    public Bill(UUID ownerUserId) {
        this.ownerUserId = ownerUserId;
    }

    public void apply(String name, BigDecimal amount, String currency, UUID categoryId, UUID accountId,
            RecurrenceRule rule, boolean autopay, int reminderDaysBefore, String notes) {
        this.name = name.strip();
        this.amount = MoneyMath.normalize(amount);
        this.currency = currency;
        this.categoryId = categoryId;
        this.accountId = accountId;
        this.recurrence = RecurrenceColumns.from(rule);
        this.autopay = autopay;
        this.reminderDaysBefore = (short) reminderDaysBefore;
        this.notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    public void setStatus(BillStatus status) {
        this.status = status;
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

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public boolean isAutopay() {
        return autopay;
    }

    public int getReminderDaysBefore() {
        return reminderDaysBefore;
    }

    public BillStatus getStatus() {
        return status;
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

    public void assignResponsible(UUID userId) {
        this.responsibleUserId = getOwnership() == Ownership.SHARED ? userId : null;
    }

    public UUID getResponsibleUserId() {
        return responsibleUserId;
    }

    /** The person expected to pay: the assigned member, or the owner. */
    public UUID effectiveResponsible() {
        return responsibleUserId != null ? responsibleUserId : getOwnerUserId();
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
