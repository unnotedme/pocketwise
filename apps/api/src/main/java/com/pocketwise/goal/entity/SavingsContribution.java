package com.pocketwise.goal.entity;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Money put toward (positive) or taken from (negative) a goal, recorded by {@code userId}. */
@Entity
@Table(name = "savings_contributions")
public class SavingsContribution extends BaseEntity {

    @Column(name = "goal_id", nullable = false, updatable = false)
    private UUID goalId;

    @Column(name = "user_id", updatable = false)
    private UUID userId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "contributed_on", nullable = false)
    private LocalDate contributedOn;

    @Column(length = 200)
    private String note;

    protected SavingsContribution() {}

    public SavingsContribution(UUID goalId, UUID userId, BigDecimal amount, LocalDate contributedOn, String note) {
        this.goalId = goalId;
        this.userId = userId;
        this.amount = MoneyMath.normalize(amount);
        this.contributedOn = contributedOn;
        this.note = note == null || note.isBlank() ? null : note.strip();
    }

    public UUID getGoalId() {
        return goalId;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getContributedOn() {
        return contributedOn;
    }

    public String getNote() {
        return note;
    }
}
