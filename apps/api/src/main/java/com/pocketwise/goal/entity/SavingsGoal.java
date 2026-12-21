package com.pocketwise.goal.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.PlanScope;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Something to save toward. Progress is the sum of its contributions. Exactly one owner column is set. */
@Entity
@Table(name = "savings_goals")
public class SavingsGoal extends BaseEntity {

    @Column(name = "owner_user_id", updatable = false)
    private UUID ownerUserId;

    @Column(name = "household_id", updatable = false)
    private UUID householdId;

    @Column(name = "created_by_user_id", updatable = false)
    private UUID createdByUserId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "target_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal targetAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "target_date")
    private LocalDate targetDate;

    @Column(name = "planned_monthly_contribution", precision = 19, scale = 2)
    private BigDecimal plannedMonthlyContribution;

    @Column(name = "archived_at")
    private Instant archivedAt;

    protected SavingsGoal() {}

    public static SavingsGoal personal(UUID userId, String currency) {
        SavingsGoal g = new SavingsGoal();
        g.ownerUserId = userId;
        g.createdByUserId = userId;
        g.currency = currency;
        return g;
    }

    public static SavingsGoal household(UUID householdId, UUID createdBy, String currency) {
        SavingsGoal g = new SavingsGoal();
        g.householdId = householdId;
        g.createdByUserId = createdBy;
        g.currency = currency;
        return g;
    }

    public void apply(String name, BigDecimal target, LocalDate targetDate, BigDecimal plannedMonthly) {
        this.name = name.strip();
        this.targetAmount = MoneyMath.normalize(target);
        this.targetDate = targetDate;
        this.plannedMonthlyContribution = plannedMonthly == null ? null : MoneyMath.normalize(plannedMonthly);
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

    public String getName() {
        return name;
    }

    public BigDecimal getTargetAmount() {
        return targetAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDate getTargetDate() {
        return targetDate;
    }

    public BigDecimal getPlannedMonthlyContribution() {
        return plannedMonthlyContribution;
    }
}
