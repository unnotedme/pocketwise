package com.pocketwise.transaction.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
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

@Entity
@Table(name = "transactions")
public class Transaction extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(name = "account_id")
    private UUID accountId;

    @Column(name = "transfer_account_id")
    private UUID transferAccountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(nullable = false, length = 200)
    private String description;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransactionDirection direction;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransactionStatus status = TransactionStatus.POSTED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15, updatable = false)
    private TransactionSource source = TransactionSource.MANUAL;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 20)
    private PaymentMethod paymentMethod;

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

    protected Transaction() {}

    public Transaction(UUID ownerUserId, TransactionSource source) {
        this.ownerUserId = ownerUserId;
        this.source = source;
    }

    /** Applies all user-editable fields at once (create and full update share one validated path). */
    public void apply(UUID accountId, UUID transferAccountId, UUID categoryId, String description, BigDecimal amount,
            String currency, TransactionDirection direction, LocalDate date, TransactionStatus status,
            PaymentMethod paymentMethod, String notes) {
        this.accountId = accountId;
        this.transferAccountId = transferAccountId;
        this.categoryId = categoryId;
        this.description = description.strip();
        this.amount = MoneyMath.normalize(amount);
        this.currency = currency;
        this.direction = direction;
        this.transactionDate = date;
        this.status = status;
        this.paymentMethod = paymentMethod;
        this.notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    public void softDelete(Instant at) {
        this.deletedAt = at;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public UUID getTransferAccountId() {
        return transferAccountId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public TransactionDirection getDirection() {
        return direction;
    }

    public LocalDate getTransactionDate() {
        return transactionDate;
    }

    public TransactionStatus getStatus() {
        return status;
    }

    public TransactionSource getSource() {
        return source;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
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
