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

    /** The provider's id when the transaction came from (or was matched with) the bank. */
    @Column(name = "provider_transaction_id", length = 100)
    private String providerTransactionId;

    /** The description the bank sent, so later bank updates don't overwrite the user's own wording. */
    @Column(name = "provider_description", length = 200)
    private String providerDescription;

    /** Set when a transaction the user entered was matched with a bank transaction instead of duplicating it. */
    @Column(name = "bank_matched_at")
    private Instant bankMatchedAt;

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

    /** A new transaction from the bank. */
    public void importFromBank(String providerTransactionId, String description) {
        this.providerTransactionId = providerTransactionId;
        this.providerDescription = truncate(description);
    }

    /**
     * The bank changed this transaction (posted, corrected the amount or date). The user's category, notes,
     * sharing and own description stay; the description follows the bank only while the user hasn't changed it.
     */
    public void updateFromBank(String providerTransactionId, BigDecimal amount, TransactionDirection direction,
            LocalDate date, TransactionStatus status, String bankDescription) {
        this.providerTransactionId = providerTransactionId;
        this.amount = MoneyMath.normalize(amount);
        this.direction = direction;
        this.transactionDate = date;
        this.status = status;
        String incoming = truncate(bankDescription);
        if (bankDescription != null && (providerDescription == null || providerDescription.equals(description))) {
            this.description = incoming;
        }
        if (bankDescription != null) {
            this.providerDescription = incoming;
        }
    }

    /** A transaction the user entered turned out to be this bank transaction. */
    public void matchBank(String providerTransactionId, String bankDescription, TransactionStatus status, Instant at) {
        this.providerTransactionId = providerTransactionId;
        this.providerDescription = truncate(bankDescription);
        this.status = status;
        this.bankMatchedAt = at;
    }

    public boolean isFromBank() {
        return providerTransactionId != null;
    }

    public String getProviderTransactionId() {
        return providerTransactionId;
    }

    public Instant getBankMatchedAt() {
        return bankMatchedAt;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        String t = s.strip();
        return t.length() <= 200 ? t : t.substring(0, 200);
    }

    /** The statement import this came from, and its fingerprint (which stops the same line being imported twice). */
    @Column(name = "import_id")
    private UUID importId;

    @Column(name = "import_fingerprint", length = 80)
    private String importFingerprint;

    public void importFromFile(UUID importId, String fingerprint) {
        this.importId = importId;
        this.importFingerprint = fingerprint;
    }

    public UUID getImportId() {
        return importId;
    }

    /** Sets the category chosen by a category rule (no other field changes). */
    public void categorize(UUID categoryId) {
        this.categoryId = categoryId;
    }

    public void softDelete(Instant at) {
        this.deletedAt = at;
    }

    public void restore() {
        this.deletedAt = null;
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
