import { zodResolver } from '@hookform/resolvers/zod';
import { quickAddSchema, type QuickAddInput } from '@pocketwise/validation';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Text } from 'react-native';
import { OptionChips } from '@/components/option-chips';
import { Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/errors';
import { useCategories, useEverydayAccountId, useInvalidateFinance } from '@/lib/finance';
import { text } from '@/theme';

export default function AddScreen() {
  const invalidate = useInvalidateFinance();
  const { data: categories = [] } = useCategories();
  const everyday = useEverydayAccountId();
  const [formError, setFormError] = useState<string | null>(null);
  const [added, setAdded] = useState<string | null>(null);
  const { control, handleSubmit, reset, setError, formState: { errors, isSubmitting } } = useForm<QuickAddInput>({
    resolver: zodResolver(quickAddSchema),
    defaultValues: { amount: '', description: '', categoryId: '', accountId: '' },
  });
  const options = [
    { value: '', label: 'No category' },
    ...categories.filter((c) => c.kind === 'EXPENSE' && !c.archived).map((c) => ({ value: c.id, label: c.name })),
  ];

  const submit = handleSubmit(async (raw) => {
    setFormError(null);
    setAdded(null);
    const v = quickAddSchema.parse(raw);
    try {
      await api.transactions.create({
        amount: v.amount,
        description: v.description,
        categoryId: v.categoryId ?? null,
        accountId: v.accountId ?? everyday,
      });
      await invalidate();
      reset();
      setAdded(v.description);
    } catch (e) {
      setFormError(applyApiError(e, setError));
    }
  });

  return (
    <Screen underHeader>
      <Text style={text.title} accessibilityRole="header">Add an expense</Text>
      <Text style={text.muted}>Dated today{everyday ? ' and taken from your everyday account' : ''}. Add more detail on the web app.</Text>
      {added && (
        <Card>
          <Text style={text.body} accessibilityLiveRegion="polite" accessibilityRole="alert">Added “{added}”.</Text>
        </Card>
      )}
      <FormError message={formError} />
      <Controller
        control={control}
        name="amount"
        render={({ field }) => (
          <TextField label="Amount" keyboardType="decimal-pad" placeholder="0.00" value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} error={errors.amount?.message} />
        )}
      />
      <Controller
        control={control}
        name="description"
        render={({ field }) => (
          <TextField label="What for?" placeholder="e.g. Coffee" value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} error={errors.description?.message} returnKeyType="done" onSubmitEditing={() => void submit()} />
        )}
      />
      <Controller
        control={control}
        name="categoryId"
        render={({ field }) => <OptionChips label="Category (optional)" options={options} value={field.value ?? ''} onChange={field.onChange} />}
      />
      <Button label="Add expense" onPress={() => void submit()} loading={isSubmitting} />
    </Screen>
  );
}
