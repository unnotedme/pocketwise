package com.pocketwise.transaction.importing;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One statement file imported into one account. The file itself is not kept. */
@Entity
@Table(name = "transaction_imports")
public class TransactionImport extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(name = "account_id", nullable = false, updatable = false)
    private UUID accountId;

    @Column(name = "file_name", nullable = false, length = 200)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private StatementModels.Format format;

    @Column(name = "imported_count", nullable = false)
    private int importedCount;

    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;

    @Column(name = "undone_at")
    private Instant undoneAt;

    protected TransactionImport() {}

    public TransactionImport(UUID ownerUserId, UUID accountId, String fileName, StatementModels.Format format) {
        this.ownerUserId = ownerUserId;
        this.accountId = accountId;
        this.fileName = fileName;
        this.format = format;
    }

    public void counts(int imported, int skipped) {
        this.importedCount = imported;
        this.skippedCount = skipped;
    }

    public void undo(Instant at) {
        this.undoneAt = at;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public UUID getAccountId() {
        return accountId;
    }

    public String getFileName() {
        return fileName;
    }

    public StatementModels.Format getFormat() {
        return format;
    }

    public int getImportedCount() {
        return importedCount;
    }

    public int getSkippedCount() {
        return skippedCount;
    }

    public Instant getUndoneAt() {
        return undoneAt;
    }
}
