import type { Transaction } from '@pocketwise/types';
import { amountInputSchema } from '@pocketwise/validation';
import { useQuery } from '@tanstack/react-query';
import { useLocalSearchParams, useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Alert, Text } from 'react-native';
import { OptionChips } from '@/components/option-chips';
import { Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { errorMessage } from '@/lib/errors';
import { money, useCategories, useInvalidateFinance } from '@/lib/finance';
import { text } from '@/theme';

/** Edit or delete one of your own transactions. Bank transactions keep the bank's amount; you can still rename and categorise them. */
export function TransactionEditor({ t, onDone }: { t: Transaction; onDone: () => void }) {
  const { data: categories = [] } = useCategories();
  const invalidate = useInvalidateFinance();
  const [description, setDescription] = useState(t.description);
  const [amount, setAmount] = useState(t.amount);
  const [categoryId, setCategoryId] = useState(t.categoryId ?? '');
  const [errors, setErrors] = useState<{ description?: string; amount?: string }>({});
  const [formError, setFormError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const kind = t.direction === 'CREDIT' ? 'INCOME' : 'EXPENSE';
  const options = [
    { value: '', label: 'No category' },
    ...categories.filter((c) => c.kind === kind && (!c.archived || c.id === t.categoryId)).map((c) => ({ value: c.id, label: c.name })),
  ];

  const save = async () => {
    const next: typeof errors = {};
    const desc = description.trim();
    if (!desc) next.description = 'Describe this transaction';
    else if (desc.length > 200) next.description = 'Keep it under 200 characters';
    const parsedAmount = t.fromBank ? null : amountInputSchema.safeParse(amount);
    if (parsedAmount && !parsedAmount.success) next.amount = parsedAmount.error.issues[0]?.message ?? 'Check the amount';
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    setFormError(null);
    try {
      await api.transactions.update(t.id, {
        description: desc,
        amount: parsedAmount?.success ? parsedAmount.data : t.amount,
        direction: t.direction,
        transactionDate: t.transactionDate,
        accountId: t.accountId,
        transferAccountId: t.transferAccountId,
        categoryId: categoryId || null,
        currency: t.currency,
        paymentMethod: t.paymentMethod,
        status: t.status,
        notes: t.notes,
      });
      await invalidate();
      onDone();
    } catch (e) {
      setFormError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  };

  const remove = () =>
    Alert.alert('Delete this transaction?', `${t.description}, ${money(t.amount, t.currency)}. Balances and budgets update straight away.`, [
      { text: 'Keep it', style: 'cancel' },
      {
        text: 'Delete',
        style: 'destructive',
        onPress: async () => {
          setBusy(true);
          try {
            await api.transactions.remove(t.id);
            await invalidate();
            onDone();
          } catch (e) {
            setFormError(errorMessage(e));
            setBusy(false);
          }
        },
      },
    ]);

  return (
    <Card style={{ gap: 12 }}>
      <FormError message={formError} />
      <TextField label="Description" value={description} onChangeText={setDescription} error={errors.description} />
      {t.fromBank ? (
        <Text style={text.muted}>Amount {money(t.amount, t.currency)}, as reported by your bank.</Text>
      ) : (
        <TextField label="Amount" keyboardType="decimal-pad" value={amount} onChangeText={setAmount} error={errors.amount} />
      )}
      {t.direction !== 'TRANSFER' && <OptionChips label="Category" options={options} value={categoryId} onChange={setCategoryId} />}
      <Button label="Save changes" loading={busy} onPress={() => void save()} />
      {!t.fromBank && <Button label="Delete transaction" variant="ghost" disabled={busy} onPress={remove} />}
    </Card>
  );
}

export default function TransactionScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const router = useRouter();
  const { data, isLoading, error } = useQuery({ queryKey: ['finance', 'transaction', id], queryFn: () => api.transactions.get(id) });
  return (
    <Screen underHeader>
      {isLoading && <ActivityIndicator accessibilityLabel="Loading transaction" />}
      {error && <FormError message="This transaction couldn’t be loaded." />}
      {data && !data.editable && <Text style={text.body}>This is another household member’s shared transaction, so only they can change it.</Text>}
      {data?.editable && <TransactionEditor t={data} onDone={() => router.back()} />}
    </Screen>
  );
}
