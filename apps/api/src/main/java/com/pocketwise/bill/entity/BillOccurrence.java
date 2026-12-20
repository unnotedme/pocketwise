package com.pocketwise.bill.entity;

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

/** One due date of a bill. Generated idempotently (unique on bill + due date). */
@Entity
@Table(name = "bill_occurrences")
public class BillOccurrence extends BaseEntity {

    @Column(name = "bill_id", nullable = false, updatable = false)
    private UUID billId;

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(name = "due_date", nullable = false, updatable = false)
    private LocalDate dueDate;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private BillOccurrenceStatus status = BillOccurrenceStatus.UPCOMING;

    protected BillOccurrence() {}

    /** Recomputes PAID vs UPCOMING after payments change. Skipped occurrences stay skipped. */
    public void applyPaidTotal(BigDecimal paidTotal) {
        if (status == BillOccurrenceStatus.SKIPPED) {
            return;
        }
        status = paidTotal.compareTo(amount) >= 0 ? BillOccurrenceStatus.PAID : BillOccurrenceStatus.UPCOMING;
    }

    public void changeAmount(BigDecimal amount) {
        this.amount = MoneyMath.normalize(amount);
    }

    public void skip() {
        this.status = BillOccurrenceStatus.SKIPPED;
    }

    public void unskip() {
        this.status = BillOccurrenceStatus.UPCOMING;
    }

    public UUID getBillId() {
        return billId;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public LocalDate getDueDate() {
        return dueDate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public BillOccurrenceStatus getStatus() {
        return status;
    }
}
