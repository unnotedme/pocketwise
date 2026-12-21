import type { BudgetingMode } from '@pocketwise/types';
import { router } from 'expo-router';
import { useState } from 'react';
import { Alert, Text } from 'react-native';
import { CURRENCY_OPTIONS, OptionChips, timezoneOptions } from '@/components/option-chips';
import { Button, Card, FormError, Screen } from '@/components/ui';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { errorMessage } from '@/lib/errors';
import { text } from '@/theme';

export default function ProfileScreen() {
  const { user, setUser, logout } = useAuth();
  const [currency, setCurrency] = useState(user?.defaultCurrency ?? 'CAD');
  const [timezone, setTimezone] = useState(user?.timezone ?? 'America/Halifax');
  const [mode, setMode] = useState<BudgetingMode>(user?.budgetingMode ?? 'PERSONAL');
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  if (!user) return null;

  return (
    <Screen underHeader>
      <Card>
        <Text style={text.heading}>{user.displayName}</Text>
        <Text style={text.muted}>{user.email}</Text>
      </Card>
      <Card style={{ gap: 20 }}>
        <Text style={text.heading} accessibilityRole="header">Preferences</Text>
        <FormError message={error} />
        {message && <Text style={text.muted} accessibilityLiveRegion="polite">{message}</Text>}
        <OptionChips label="Currency" options={CURRENCY_OPTIONS} value={currency} onChange={setCurrency} />
        <OptionChips label="Timezone" options={timezoneOptions(timezone)} value={timezone} onChange={setTimezone} />
        <OptionChips<BudgetingMode>
          label="Budgeting style"
          options={[{ value: 'PERSONAL', label: 'Just me' }, { value: 'PERSONAL_AND_HOUSEHOLD', label: 'Me and my household' }]}
          value={mode}
          onChange={setMode}
        />
        <Button
          label="Save preferences"
          loading={saving}
          onPress={async () => {
            setSaving(true);
            setError(null);
            setMessage(null);
            try {
              setUser(await api.users.update({ defaultCurrency: currency, timezone, budgetingMode: mode }));
              setMessage('Saved.');
            } catch (e) {
              setError(errorMessage(e));
            } finally {
              setSaving(false);
            }
          }}
        />
      </Card>
      <Button label="Reminder settings" variant="secondary" onPress={() => router.push('/notification-settings')} />
      <Button
        label="Sign out"
        variant="secondary"
        onPress={() =>
          Alert.alert('Sign out?', 'You can sign back in any time.', [
            { text: 'Cancel', style: 'cancel' },
            { text: 'Sign out', onPress: async () => { await logout(); router.replace('/login'); } },
          ])
        }
      />
      <Text style={text.muted}>Password changes and account deletion are available on the web app under Settings.</Text>
    </Screen>
  );
}
