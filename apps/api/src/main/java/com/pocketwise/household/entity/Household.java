package com.pocketwise.household.entity;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "households")
public class Household extends BaseEntity {

    @Column(nullable = false, length = 80)
    private String name;

    /** Household totals (shared spending, budgets, contributions) are computed in this currency. */
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_by_user_id")
    private UUID createdByUserId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected Household() {}

    public Household(String name, String currency, UUID createdByUserId) {
        rename(name);
        this.currency = currency;
        this.createdByUserId = createdByUserId;
    }

    public void rename(String name) {
        this.name = name.strip();
    }

    public void delete(Instant at) {
        this.deletedAt = at;
    }

    public String getName() {
        return name;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
