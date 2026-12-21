import { syncedLabel, type BankConnection } from '@pocketwise/types';
import { useState } from 'react';
import { Text, View } from 'react-native';
import { Badge, Button, Card } from '@/components/ui';
import { api } from '@/lib/api';
import { useBankConnections, useBankStatus, useInvalidateFinance } from '@/lib/finance';
import { text } from '@/theme';

/**
 * Bank connections on the dashboard: when each last synced, and anything that needs attention. Connecting
 * and signing in again happen on the web app (the provider's sign-in isn't built into the mobile app yet).
 * Renders nothing when bank linking is off or nothing is connected.
 */
export function BankStatusCard() {
  const { data: status } = useBankStatus();
  const { data: connections = [] } = useBankConnections(!!status?.available);
  if (!status?.available || connections.length === 0) return null;
  return (
    <Card>
      <Text style={text.heading} accessibilityRole="header">Connected banks</Text>
      {connections.map((c) => (
        <ConnectionRow key={c.id} connection={c} />
      ))}
    </Card>
  );
}

function ConnectionRow({ connection: c }: { connection: BankConnection }) {
  const invalidate = useInvalidateFinance();
  const [busy, setBusy] = useState(false);
  const [note, setNote] = useState<string | null>(null);
  const attention = c.status === 'NEEDS_REAUTH' || c.status === 'ERROR';
  return (
    <View style={{ gap: 6, paddingVertical: 6 }}>
      <View style={{ flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: 8 }}>
        <Text style={[text.body, { fontWeight: '600' }]}>{c.institutionName}</Text>
        {c.mock && <Badge label="Test data" />}
        {c.status === 'NEEDS_REAUTH' && <Badge label="Needs you to sign in" />}
        {c.status === 'ERROR' && <Badge label="Sync paused" />}
      </View>
      <Text style={text.muted}>{syncedLabel(c.lastSyncedAt)}</Text>
      {c.message && <Text style={text.body}>{c.message}</Text>}
      {c.status === 'NEEDS_REAUTH' ? (
        <Text style={text.muted}>Open Pocketwise on the web and choose Reconnect on the Accounts page.</Text>
      ) : (
        <Button
          variant="secondary"
          label={busy ? 'Syncing…' : 'Sync now'}
          disabled={busy}
          onPress={async () => {
            setBusy(true);
            setNote(null);
            try {
              await api.bank.sync(c.id);
              await invalidate();
              setNote('Up to date.');
            } catch (e) {
              setNote(e instanceof Error ? e.message : 'We couldn’t sync just now. Please try again.');
            } finally {
              setBusy(false);
            }
          }}
        />
      )}
      {note && !attention && (
        <Text style={text.muted} accessibilityLiveRegion="polite">
          {note}
        </Text>
      )}
    </View>
  );
}
