import { relativeDay, type ContributionResult, type HouseholdSummary, type MyHousehold, type SplitMethod } from '@pocketwise/types';
import { householdNameSchema } from '@pocketwise/validation';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { ActivityIndicator, RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Progress } from '@/components/household/progress';
import { OptionChips } from '@/components/option-chips';
import { Button, Card, FormError, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/errors';
import { financeKeys, money, useHouseholdSummary, useInvalidateFinance, useLocale, useMyHousehold } from '@/lib/finance';
import { text, theme } from '@/theme';

export default function HouseholdScreen() {
  const mine = useMyHousehold();
  const household = mine.data?.household ?? null;
  const summary = useHouseholdSummary(Boolean(household));
  const refreshing = mine.isRefetching || summary.isRefetching;

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.colors.background }} edges={['left', 'right']}>
      <ScrollView
        contentContainerStyle={styles.content}
        keyboardShouldPersistTaps="handled"
        refreshControl={<RefreshControl refreshing={refreshing} onRefresh={() => void Promise.all([mine.refetch(), household ? summary.refetch() : null])} />}
      >
        <Text style={text.title} accessibilityRole="header">{household?.name ?? 'Household'}</Text>
        {mine.isLoading && <ActivityIndicator accessibilityLabel="Loading household" />}
        {mine.error && <Card><Text style={text.body}>We couldn’t load your household. Pull down to try again.</Text></Card>}
        {mine.data && <Invitations data={mine.data} />}
        {mine.data && !household && <NoHousehold data={mine.data} />}
        {household && summary.isLoading && <ActivityIndicator accessibilityLabel="Loading household summary" />}
        {household && summary.error && <Card><Text style={text.body}>We couldn’t load the summary. Pull down to try again.</Text></Card>}
        {summary.data && <Overview s={summary.data} />}
        {summary.data && <QuickSplit s={summary.data} />}
        {household && (
          <Text style={text.muted}>Invite members, change roles or leave from the web app. Only what each person shares appears here.</Text>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

function useApply() {
  const qc = useQueryClient();
  const invalidate = useInvalidateFinance();
  return async (next: MyHousehold) => {
    qc.setQueryData(financeKeys.household, next);
    await invalidate();
  };
}

function Invitations({ data }: { data: MyHousehold }) {
  const apply = useApply();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  if (data.invitations.length === 0) return null;
  const inHousehold = Boolean(data.household);
  const act = async (key: string, fn: () => Promise<MyHousehold>) => {
    setError(null);
    setBusy(key);
    try {
      await apply(await fn());
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(null);
    }
  };
  return (
    <Card>
      <Text style={text.heading}>Invitations</Text>
      <Text style={text.muted}>
        {inHousehold ? 'Leave your current household on the web app to accept another.' : 'Joining shares nothing automatically. You choose what to share.'}
      </Text>
      <FormError message={error} />
      {data.invitations.map((i) => (
        <View key={i.id} style={styles.block}>
          <Text style={text.body}>{i.householdName}, from {i.invitedByName}</Text>
          <Button label={`Join ${i.householdName}`} disabled={inHousehold} loading={busy === `a${i.id}`} onPress={() => void act(`a${i.id}`, () => api.household.accept(i.id))} />
          <Button label="Decline" variant="ghost" loading={busy === `d${i.id}`} onPress={() => void act(`d${i.id}`, () => api.household.decline(i.id))} />
        </View>
      ))}
    </Card>
  );
}

function NoHousehold({ data }: { data: MyHousehold }) {
  const apply = useApply();
  const [name, setName] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string | undefined>();
  const [busy, setBusy] = useState(false);
  if (!data.emailVerified) {
    return (
      <Card>
        <Text style={text.heading}>Confirm your email first</Text>
        <Text style={text.muted}>Households need a confirmed email, so invitations reach the right person. Check your inbox for our link.</Text>
      </Card>
    );
  }
  const create = async () => {
    setError(null);
    const parsed = householdNameSchema.safeParse({ name });
    if (!parsed.success) {
      setFieldError(parsed.error.issues[0]?.message);
      return;
    }
    setFieldError(undefined);
    setBusy(true);
    try {
      await apply(await api.household.create(parsed.data.name));
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Card>
      <Text style={text.heading}>Start a household</Text>
      <Text style={text.muted}>Share bills, budgets and goals with a partner or roommates. Your spending stays private unless you share it.</Text>
      <FormError message={error} />
      <TextField label="Household name" placeholder="e.g. Maple Street" value={name} onChangeText={setName} error={fieldError} returnKeyType="done" onSubmitEditing={() => void create()} />
      <Button label="Create household" loading={busy} onPress={() => void create()} />
    </Card>
  );
}

function Overview({ s }: { s: HouseholdSummary }) {
  const locale = useLocale();
  const c = s.currency;
  return (
    <>
      <Card>
        <Text style={text.muted}>Shared spending this month</Text>
        <Text style={styles.big}>{money(s.sharedSpent, c)}</Text>
        <Text style={text.muted}>Shared bills: {money(s.billsPaidThisMonth, c)} paid of {money(s.billsThisMonth, c)} this month</Text>
      </Card>
      <Card>
        <Text style={text.heading}>Members</Text>
        {s.members.map((m) => (
          <View key={m.userId} style={styles.row}>
            <Text style={[text.body, { flex: 1 }]}>{m.displayName}{m.me ? ' (you)' : ''}</Text>
            <Text style={text.body} accessibilityLabel={`${m.displayName} shared spending ${money(m.sharedSpent, c)}`}>{money(m.sharedSpent, c)}</Text>
          </View>
        ))}
      </Card>
      {s.upcomingBills.length > 0 && (
        <Card>
          <Text style={text.heading}>Upcoming shared bills</Text>
          {s.upcomingBills.slice(0, 6).map((o) => {
            const who = s.members.find((m) => m.userId === o.responsibleUserId);
            return (
              <View key={o.id} style={styles.row}>
                <View style={{ flex: 1 }}>
                  <Text style={text.body}>{o.billName}</Text>
                  <Text style={text.muted}>
                    {relativeDay(o.dueDate, s.today, locale)}{who ? ` · ${who.me ? 'you pay' : `${who.displayName} pays`}` : ''}
                  </Text>
                </View>
                <Text style={text.body}>{money(o.remainingAmount, o.currency)}</Text>
              </View>
            );
          })}
        </Card>
      )}
      {(s.budgets.length > 0 || s.goals.length > 0) && (
        <Card>
          <Text style={text.heading}>Budgets and goals</Text>
          {s.budgets.map((b) => (
            <View key={b.id} style={styles.block}>
              <Text style={text.body}>{b.categoryName ?? 'All shared spending'}</Text>
              <Progress percent={b.percentUsed} label={`${b.categoryName ?? 'All shared spending'}: ${b.percentUsed}% used`} tone={b.state === 'OVER' ? 'over' : b.state === 'NEARING' ? 'nearing' : 'default'} />
              <Text style={text.muted}>{b.summary}</Text>
            </View>
          ))}
          {s.goals.map((g) => (
            <View key={g.id} style={styles.block}>
              <Text style={text.body}>{g.name}</Text>
              <Progress percent={g.percentComplete} label={`${g.name}: ${g.percentComplete}% saved`} />
              <Text style={text.muted}>{money(g.savedAmount, c)} of {money(g.targetAmount, c)}</Text>
            </View>
          ))}
        </Card>
      )}
    </>
  );
}

const METHODS: { value: Extract<SplitMethod, 'EQUAL' | 'INCOME'>; label: string }[] = [
  { value: 'EQUAL', label: 'Split equally' },
  { value: 'INCOME', label: 'By income' },
];

/** The two common splits of shared bills; custom percentages and amounts are on the web app. */
function QuickSplit({ s }: { s: HouseholdSummary }) {
  const [method, setMethod] = useState<'EQUAL' | 'INCOME'>('EQUAL');
  const [result, setResult] = useState<ContributionResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  if (s.members.length < 2) return null;
  const run = async () => {
    setError(null);
    setBusy(true);
    try {
      setResult(await api.household.contributions({ method, basis: method === 'INCOME' ? 'NET' : undefined }));
    } catch (e) {
      setResult(null);
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <Card>
      <Text style={text.heading}>Who puts in what</Text>
      <Text style={text.muted}>Splits your shared bills ({money(s.sharedBillsMonthly, s.currency)} a month). Nothing is saved or charged.</Text>
      <OptionChips label="Split" options={METHODS} value={method} onChange={(m) => { setMethod(m); setResult(null); }} />
      <Button label="Calculate" variant="secondary" loading={busy} onPress={() => void run()} />
      <FormError message={error} />
      {result && (
        <View accessibilityLiveRegion="polite" style={styles.block}>
          {result.members.map((m) => (
            <View key={m.userId} style={styles.row}>
              <View style={{ flex: 1 }}>
                <Text style={text.body}>{m.displayName}</Text>
                <Text style={text.muted}>{m.percent}% · {m.explanation}</Text>
              </View>
              <Text style={text.heading}>{money(m.amount, result.currency)}</Text>
            </View>
          ))}
          {result.notes.map((n, i) => <Text key={i} style={text.muted}>{n}</Text>)}
        </View>
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  content: { padding: theme.spacing[5], gap: theme.spacing[4] },
  big: { fontSize: 32, fontWeight: '600', color: theme.colors.textPrimary },
  row: { flexDirection: 'row', alignItems: 'center', gap: theme.spacing[3], paddingVertical: theme.spacing[1] },
  block: { gap: theme.spacing[2], paddingVertical: theme.spacing[1] },
});
