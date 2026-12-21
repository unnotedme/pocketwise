import type { Budget, SavingsGoal } from '@pocketwise/types';
import { fieldErrors, goalContributionSchema } from '@pocketwise/validation';
import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { Progress } from '@/components/household/progress';
import { Badge, Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { errorMessage } from '@/lib/errors';
import { money, useBudgets, useGoals, useInvalidateFinance, useToday } from '@/lib/finance';
import { MIN_TOUCH, text, theme } from '@/theme';

function BudgetRow({ b }: { b: Budget }) {
  const name = b.categoryName ?? 'Overall budget';
  return (
    <View style={{ gap: 6, paddingVertical: 6 }}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', gap: 8 }}>
        <Text style={[text.body, { fontWeight: '600', flexShrink: 1 }]}>{name}</Text>
        {b.scope === 'HOUSEHOLD' && <Badge label="Shared" />}
      </View>
      <Progress
        percent={b.percentUsed}
        label={`${name}: ${b.summary}`}
        tone={b.state === 'OVER' ? 'over' : b.state === 'NEARING' ? 'nearing' : 'default'}
      />
      <Text style={text.muted}>{b.summary}</Text>
    </View>
  );
}

export function GoalRow({ g, onSaved }: { g: SavingsGoal; onSaved: () => void }) {
  const today = useToday();
  const [open, setOpen] = useState(false);
  const [amount, setAmount] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const save = async () => {
    const parsed = goalContributionSchema.safeParse({ amount, withdrawal: false, note: '' });
    if (!parsed.success) {
      setError(fieldErrors(parsed.error).amount ?? 'Check the amount');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      await api.goals.contribute(g.id, { amount: parsed.data.amount, contributedOn: today });
      setAmount('');
      setOpen(false);
      onSaved();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setSaving(false);
    }
  };

  return (
    <View style={{ gap: 6, paddingVertical: 6 }}>
      <View style={{ flexDirection: 'row', justifyContent: 'space-between', gap: 8 }}>
        <Text style={[text.body, { fontWeight: '600', flexShrink: 1 }]}>{g.name}</Text>
        {g.reached ? <Badge label="Reached" /> : g.scope === 'HOUSEHOLD' ? <Badge label="Shared" /> : null}
      </View>
      <Progress percent={g.percentComplete} label={`${g.name}: ${money(g.savedAmount, g.currency)} of ${money(g.targetAmount, g.currency)} saved`} />
      <Text style={text.muted}>
        {money(g.savedAmount, g.currency)} of {money(g.targetAmount, g.currency)}
        {g.suggestedMonthly ? ` · about ${money(g.suggestedMonthly, g.currency)} a month reaches it on time` : ''}
      </Text>
      {g.editable && !g.reached && !open && (
        <Pressable accessibilityRole="button" onPress={() => setOpen(true)} style={{ minHeight: MIN_TOUCH, justifyContent: 'center' }}>
          <Text style={{ color: theme.colors.primary, fontWeight: '600' }}>Add to {g.name}</Text>
        </Pressable>
      )}
      {open && (
        <View style={{ gap: 8 }}>
          <TextField label={`Amount to add to ${g.name}`} keyboardType="decimal-pad" value={amount} onChangeText={setAmount} error={error ?? undefined} />
          <View style={{ flexDirection: 'row', gap: 8 }}>
            <View style={{ flex: 1 }}><Button label="Add" loading={saving} onPress={() => void save()} /></View>
            <View style={{ flex: 1 }}><Button label="Cancel" variant="ghost" onPress={() => { setOpen(false); setError(null); }} /></View>
          </View>
        </View>
      )}
    </View>
  );
}

export default function PlanScreen() {
  const router = useRouter();
  const invalidate = useInvalidateFinance();
  const budgets = useBudgets();
  const goals = useGoals();

  return (
    <Screen underHeader>
      <Card style={{ gap: 4 }}>
        <Text style={text.heading} accessibilityRole="header">Budgets this month</Text>
        {budgets.isLoading && <ActivityIndicator accessibilityLabel="Loading budgets" />}
        {budgets.error && <FormError message="Budgets couldn’t be loaded. Pull to refresh or try again later." />}
        {budgets.data?.length === 0 && <Text style={text.muted}>No budgets yet. You can set them up on the web app under Budgets.</Text>}
        {budgets.data?.map((b) => <BudgetRow key={b.id} b={b} />)}
      </Card>
      <Card style={{ gap: 4 }}>
        <Text style={text.heading} accessibilityRole="header">Savings goals</Text>
        {goals.isLoading && <ActivityIndicator accessibilityLabel="Loading savings goals" />}
        {goals.error && <FormError message="Savings goals couldn’t be loaded." />}
        {goals.data?.length === 0 && <Text style={text.muted}>No goals yet. Create one on the web app under Savings Goals.</Text>}
        {goals.data?.map((g) => <GoalRow key={g.id} g={g} onSaved={() => void invalidate()} />)}
      </Card>
      <Button label="Reports" variant="secondary" onPress={() => router.push('/reports')} />
      <Button label="Accounts" variant="secondary" onPress={() => router.push('/accounts')} />
    </Screen>
  );
}
