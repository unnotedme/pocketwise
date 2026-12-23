package com.pocketwise.transaction.importing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionImportRepository extends JpaRepository<TransactionImport, UUID> {

    List<TransactionImport> findTop20ByOwnerUserIdOrderByCreatedAtDesc(UUID ownerUserId);

    Optional<TransactionImport> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);
}
