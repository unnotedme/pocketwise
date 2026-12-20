import type { BudgetingMode } from '@pocketwise/types';
import { Redirect, router } from 'expo-router';
import { useState } from 'react';
import { Text } from 'react-native';
import { CURRENCY_OPTIONS, OptionChips, timezoneOptions } from '@/components/option-chips';
import { Button, Card, FormError, Screen } from '@/components/ui';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { errorMessage } from '@/lib/errors';
import { text, theme } from '@/theme';

export default function OnboardingScreen() {
  const { status, user, setUser } = useAuth();
  const [currency, setCurrency] = useState(user?.defaultCurrency ?? 'CAD');
  const [timezone, setTimezone] = useState(user?.timezone ?? 'America/Halifax');
  const [mode, setMode] = useState<BudgetingMode>(user?.budgetingMode ?? 'PERSONAL');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (status === 'anonymous') return <Redirect href="/login" />;
  if (!user) return null;

  return (
    <Screen>
      <Text style={[text.title, { marginTop: theme.spacing[6] }]} accessibilityRole="header">Welcome, {user.displayName}!</Text>
      <Text style={text.muted}>A few basics so your numbers make sense. You can change these any time.</Text>
      <Card style={{ gap: theme.spacing[5] }}>
        <FormError message={error} />
        <OptionChips label="Currency" options={CURRENCY_OPTIONS} value={currency} onChange={setCurrency} />
        <OptionChips label="Timezone" options={timezoneOptions(timezone)} value={timezone} onChange={setTimezone} />
        <OptionChips<BudgetingMode>
          label="How will you use Pocketwise?"
          options={[{ value: 'PERSONAL', label: 'Just me' }, { value: 'PERSONAL_AND_HOUSEHOLD', label: 'Me and my household' }]}
          value={mode}
          onChange={setMode}
        />
        <Button
          label="Go to my dashboard"
          loading={saving}
          onPress={async () => {
            setSaving(true);
            setError(null);
            try {
              await api.users.update({ defaultCurrency: currency, timezone, budgetingMode: mode });
              setUser(await api.users.completeOnboarding());
              router.replace('/(tabs)');
            } catch (e) {
              setError(errorMessage(e));
              setSaving(false);
            }
          }}
        />
      </Card>
    </Screen>
  );
}
