package com.pocketwise.income.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One scheduled payday. Rows are generated idempotently (unique on source + date). */
@Entity
@Table(name = "income_occurrences")
public class IncomeOccurrence extends BaseEntity {

    @Column(name = "income_source_id", nullable = false, updatable = false)
    private UUID incomeSourceId;

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(name = "expected_date", nullable = false, updatable = false)
    private LocalDate expectedDate;

    @Column(name = "expected_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal expectedAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private IncomeOccurrenceStatus status = IncomeOccurrenceStatus.EXPECTED;

    @Column(name = "received_amount", precision = 19, scale = 2)
    private BigDecimal receivedAmount;

    @Column(name = "received_on")
    private LocalDate receivedOn;

    @Column(name = "transaction_id")
    private UUID transactionId;

    protected IncomeOccurrence() {}

    public void markReceived(BigDecimal amount, LocalDate on, UUID transactionId) {
        this.status = IncomeOccurrenceStatus.RECEIVED;
        this.receivedAmount = MoneyMath.normalize(amount);
        this.receivedOn = on;
        this.transactionId = transactionId;
    }

    public void markMissed() {
        this.status = IncomeOccurrenceStatus.MISSED;
        this.receivedAmount = null;
        this.receivedOn = null;
        this.transactionId = null;
    }

    public void resetToExpected() {
        this.status = IncomeOccurrenceStatus.EXPECTED;
        this.receivedAmount = null;
        this.receivedOn = null;
        this.transactionId = null;
    }

    public UUID getIncomeSourceId() {
        return incomeSourceId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public LocalDate getExpectedDate() {
        return expectedDate;
    }

    public BigDecimal getExpectedAmount() {
        return expectedAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public IncomeOccurrenceStatus getStatus() {
        return status;
    }

    public BigDecimal getReceivedAmount() {
        return receivedAmount;
    }

    public LocalDate getReceivedOn() {
        return receivedOn;
    }

    public UUID getTransactionId() {
        return transactionId;
    }
}
