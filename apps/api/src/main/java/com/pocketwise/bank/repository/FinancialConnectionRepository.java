package com.pocketwise.bank.repository;

import com.pocketwise.bank.entity.FinancialConnection;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FinancialConnectionRepository extends JpaRepository<FinancialConnection, UUID> {

    @Query("SELECT c FROM FinancialConnection c WHERE c.ownerUserId = :userId AND c.status <> com.pocketwise.bank.entity.ConnectionStatus.REVOKED ORDER BY c.createdAt")
    List<FinancialConnection> findLiveForOwner(@Param("userId") UUID userId);

    Optional<FinancialConnection> findByIdAndOwnerUserId(UUID id, UUID ownerUserId);

    Optional<FinancialConnection> findByProviderAndProviderItemId(String provider, String providerItemId);

    @Query("SELECT c.id FROM FinancialConnection c WHERE c.status = com.pocketwise.bank.entity.ConnectionStatus.ACTIVE AND c.provider = :provider AND c.createdAt > :since")
    List<UUID> findActiveIdsConnectedSince(@Param("provider") String provider, @Param("since") Instant since);

    @Query("SELECT c.id FROM FinancialConnection c WHERE c.status = com.pocketwise.bank.entity.ConnectionStatus.ACTIVE AND c.provider = :provider")
    List<UUID> findActiveIds(@Param("provider") String provider);
}
