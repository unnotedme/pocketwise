package com.pocketwise.bank.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.entity.ConnectionStatus;
import com.pocketwise.bank.entity.FinancialConnection;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A bank connected moments ago is checked again soon, not at the next six-hourly sync. */
class BankSyncSchedulerTest {

    static final Instant NOW = Instant.parse("2026-12-31T15:00:00Z");

    final BankDataProvider provider = mock(BankDataProvider.class);
    final FinancialConnectionRepository connections = mock(FinancialConnectionRepository.class);
    final BankSyncService sync = mock(BankSyncService.class);
    final BankSyncScheduler scheduler = new BankSyncScheduler(
            new BankProperties("plaid", null, null, null, null, true, null, null, 0, null),
            new BankIntegration(provider, null), connections, sync, Clock.fixed(NOW, ZoneOffset.UTC));
    final FinancialConnection connection = new FinancialConnection(UUID.randomUUID(), "PLAID", "item", "Test Bank");

    @BeforeEach
    void setUp() {
        when(provider.id()).thenReturn("PLAID");
        when(connections.findActiveIdsConnectedSince("PLAID", NOW.minus(BankSyncScheduler.NEW_CONNECTION)))
                .thenReturn(List.of(connection.getId()));
        when(connections.findById(connection.getId())).thenReturn(Optional.of(connection));
        when(sync.sync(any())).thenReturn(new BankSyncService.SyncResult(true, 0, 0, 0, 0, ConnectionStatus.ACTIVE, null));
    }

    @Test
    void aNewConnectionIsSyncedAgainWithinSeconds() {
        connection.syncAttempted(NOW.minusSeconds(30));
        scheduler.runNewConnections();
        verify(sync).sync(connection.getId());
    }

    @Test
    void butNotRightAfterAnotherAttemptAndNeverForTheMockBank() {
        connection.syncAttempted(NOW.minusSeconds(5));
        scheduler.runNewConnections();
        connection.syncAttempted(NOW.minusSeconds(30));
        when(provider.isMock()).thenReturn(true);
        scheduler.runNewConnections();
        verify(sync, never()).sync(any());
    }

    @Test
    void theUserIsToldTransactionsAreOnTheirWayUntilTheyArrive() {
        connection.synced("", NOW); // what Plaid returns before it is ready
        assertThat(BankConnectionService.message(connection)).contains("still sending your transactions");
        connection.synced("cursor-1", NOW);
        assertThat(BankConnectionService.message(connection)).isNull();
    }
}
