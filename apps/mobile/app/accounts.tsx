import { ACCOUNT_TYPE_LABELS, ACCOUNT_TYPES, type AccountType } from '@pocketwise/types';
import { accountSchema, fieldErrors } from '@pocketwise/validation';
import { useState } from 'react';
import { ActivityIndicator, Text, View } from 'react-native';
import { OptionChips } from '@/components/option-chips';
import { Badge, Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { errorMessage } from '@/lib/errors';
import { money, useAccounts, useInvalidateFinance } from '@/lib/finance';
import { text } from '@/theme';

export default function AccountsScreen() {
  const { user } = useAuth();
  const { data, isLoading, error } = useAccounts();
  const invalidate = useInvalidateFinance();
  const [adding, setAdding] = useState(false);
  const [name, setName] = useState('');
  const [type, setType] = useState<AccountType>('CHEQUING');
  const [balance, setBalance] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const accounts = data?.filter((a) => !a.archived) ?? [];

  const save = async () => {
    const parsed = accountSchema.safeParse({
      name, type, currency: user?.defaultCurrency ?? 'CAD', institutionName: '', mask: '',
      currentBalance: balance, includeInAvailable: type === 'CHEQUING' || type === 'CASH',
    });
    if (!parsed.success) {
      setErrors(fieldErrors(parsed.error));
      return;
    }
    setErrors({});
    setFormError(null);
    setSaving(true);
    try {
      const v = parsed.data;
      await api.accounts.create({
        name: v.name, type: v.type, currency: v.currency, currentBalance: v.currentBalance,
        includeInAvailable: v.includeInAvailable,
      });
      await invalidate();
      setAdding(false);
      setName('');
      setBalance('');
    } catch (e) {
      setFormError(errorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Screen underHeader>
      {isLoading && <ActivityIndicator accessibilityLabel="Loading accounts" />}
      {error && <FormError message="Accounts couldn’t be loaded. Please try again." />}
      {data && accounts.length === 0 && !adding && (
        <Card><Text style={text.body}>No accounts yet. Add your everyday account to see what’s available to spend.</Text></Card>
      )}
      {accounts.length > 0 && (
        <Card style={{ gap: 12 }}>
          {accounts.map((a) => (
            <View key={a.id} style={{ flexDirection: 'row', justifyContent: 'space-between', gap: 8 }} accessible
              accessibilityLabel={`${a.name}, ${ACCOUNT_TYPE_LABELS[a.type]}, balance ${money(a.currentBalance, a.currency)}${a.connectionId ? ', linked to bank' : ''}`}>
              <View style={{ flex: 1, gap: 2 }}>
                <Text style={[text.body, { fontWeight: '600' }]}>{a.name}</Text>
                <Text style={text.muted}>{ACCOUNT_TYPE_LABELS[a.type]}{a.includeInAvailable ? ' · counts toward available to spend' : ''}</Text>
                {a.connectionId && <Badge label="Linked to bank" />}
              </View>
              <Text style={[text.body, { fontVariant: ['tabular-nums'] }]}>{money(a.currentBalance, a.currency)}</Text>
            </View>
          ))}
        </Card>
      )}
      {adding ? (
        <Card style={{ gap: 12 }}>
          <Text style={text.heading} accessibilityRole="header">Add an account</Text>
          <FormError message={formError} />
          <TextField label="Account name" value={name} onChangeText={setName} error={errors.name} />
          <OptionChips<AccountType> label="Type" options={ACCOUNT_TYPES.map((t) => ({ value: t, label: ACCOUNT_TYPE_LABELS[t] }))} value={type} onChange={setType} />
          <TextField label="Current balance" keyboardType="numbers-and-punctuation" value={balance} onChangeText={setBalance}
            error={errors.currentBalance} hint="For a credit card, enter what you owe as a negative number." />
          <Button label="Save account" loading={saving} onPress={() => void save()} />
          <Button label="Cancel" variant="ghost" onPress={() => setAdding(false)} />
        </Card>
      ) : (
        <Button label="Add an account" variant="secondary" onPress={() => setAdding(true)} />
      )}
      <Text style={text.muted}>Connecting a bank is available on the web app under Accounts.</Text>
    </Screen>
  );
}
