package com.pocketwise.bill.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A (possibly partial) payment toward one bill occurrence. */
@Entity
@Table(name = "bill_payments")
public class BillPayment extends BaseEntity {

    @Column(name = "bill_occurrence_id", nullable = false, updatable = false)
    private UUID billOccurrenceId;

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "paid_on", nullable = false)
    private LocalDate paidOn;

    @Column(name = "transaction_id")
    private UUID transactionId;

    protected BillPayment() {}

    public BillPayment(UUID billOccurrenceId, UUID ownerUserId, BigDecimal amount, LocalDate paidOn, UUID transactionId) {
        this.billOccurrenceId = billOccurrenceId;
        this.ownerUserId = ownerUserId;
        this.amount = MoneyMath.normalize(amount);
        this.paidOn = paidOn;
        this.transactionId = transactionId;
    }

    public UUID getBillOccurrenceId() {
        return billOccurrenceId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getPaidOn() {
        return paidOn;
    }

    public UUID getTransactionId() {
        return transactionId;
    }
}
