package com.pocketwise.budget.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.PlanScope;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A monthly spending limit: overall (no category) or for one expense category. Exactly one owner column is set. */
@Entity
@Table(name = "budgets")
public class Budget extends BaseEntity {

    @Column(name = "owner_user_id", updatable = false)
    private UUID ownerUserId;

    @Column(name = "household_id", updatable = false)
    private UUID householdId;

    @Column(name = "created_by_user_id", updatable = false)
    private UUID createdByUserId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "warn_at_percent", nullable = false)
    private short warnAtPercent = 80;

    @Column(name = "archived_at")
    private Instant archivedAt;

    protected Budget() {}

    public static Budget personal(UUID userId, String currency) {
        Budget b = new Budget();
        b.ownerUserId = userId;
        b.createdByUserId = userId;
        b.currency = currency;
        return b;
    }

    public static Budget household(UUID householdId, UUID createdBy, String currency) {
        Budget b = new Budget();
        b.householdId = householdId;
        b.createdByUserId = createdBy;
        b.currency = currency;
        return b;
    }

    public void apply(UUID categoryId, BigDecimal amount, int warnAtPercent) {
        this.categoryId = categoryId;
        this.amount = MoneyMath.normalize(amount);
        this.warnAtPercent = (short) warnAtPercent;
    }

    public void archive(Instant at) {
        this.archivedAt = at;
    }

    public PlanScope scope() {
        return householdId != null ? PlanScope.HOUSEHOLD : PlanScope.PERSONAL;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public UUID getHouseholdId() {
        return householdId;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public int getWarnAtPercent() {
        return warnAtPercent;
    }
}
