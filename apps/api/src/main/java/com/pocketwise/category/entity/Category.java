package com.pocketwise.category.entity;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Transaction category. {@code ownerUserId == null} marks a read-only system default. */
@Entity
@Table(name = "categories")
public class Category extends BaseEntity {

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(nullable = false, length = 60)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CategoryKind kind;

    @Column(nullable = false, length = 40)
    private String icon;

    @Column(nullable = false, length = 7)
    private String color;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 1000;

    @Column(name = "archived_at")
    private Instant archivedAt;

    protected Category() {}

    public Category(UUID ownerUserId, String name, CategoryKind kind, String icon, String color) {
        this.ownerUserId = ownerUserId;
        this.name = name.strip();
        this.kind = kind;
        this.icon = icon;
        this.color = color;
    }

    public boolean isSystem() {
        return ownerUserId == null;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public void rename(String name) {
        this.name = name.strip();
    }

    public void restyle(String icon, String color) {
        if (icon != null) {
            this.icon = icon;
        }
        if (color != null) {
            this.color = color;
        }
    }

    public void archive(Instant at) {
        this.archivedAt = at;
    }

    public void unarchive() {
        this.archivedAt = null;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getName() {
        return name;
    }

    public CategoryKind getKind() {
        return kind;
    }

    public String getIcon() {
        return icon;
    }

    public String getColor() {
        return color;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
