import { formatDate, type BillOccurrence, type IncomeOccurrence } from '@pocketwise/types';
import { useState } from 'react';
import { ActivityIndicator, Alert, RefreshControl, SectionList, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Badge, Button } from '@/components/ui';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/errors';
import { money, useAgenda, useEverydayAccountId, useInvalidateFinance, useLocale, useToday } from '@/lib/finance';
import { text, theme } from '@/theme';

type Item = { kind: 'bill'; bill: BillOccurrence } | { kind: 'income'; income: IncomeOccurrence };

const BILL_LABEL: Record<BillOccurrence['status'], string> = {
  UPCOMING: 'Upcoming', DUE: 'Due today', OVERDUE: 'Past due', PAID: 'Paid', SKIPPED: 'Skipped',
};

/** Agenda view: next 30 days (plus last week) of bills and paydays, with mark paid / received. */
export default function CalendarScreen() {
  const today = useToday();
  const locale = useLocale();
  const everyday = useEverydayAccountId();
  const invalidate = useInvalidateFinance();
  const { data, isLoading, error, refetch, isRefetching } = useAgenda(today);
  const [busy, setBusy] = useState<string | null>(null);

  const byDate = new Map<string, Item[]>();
  data?.bills.forEach((b) => byDate.set(b.dueDate, [...(byDate.get(b.dueDate) ?? []), { kind: 'bill', bill: b }]));
  data?.income.forEach((i) => byDate.set(i.expectedDate, [...(byDate.get(i.expectedDate) ?? []), { kind: 'income', income: i }]));
  const sections = [...byDate.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    // Past days only matter while something is still open.
    .filter(([d, items]) => d >= today || items.some((i) => (i.kind === 'bill' ? ['OVERDUE', 'DUE'].includes(i.bill.status) : i.income.status === 'EXPECTED')))
    .map(([date, items]) => ({ title: date, data: items }));

  const run = async (id: string, fn: () => Promise<unknown>) => {
    setBusy(id);
    try {
      await fn();
      await invalidate();
    } catch (e) {
      Alert.alert('That didn’t work', applyApiError(e));
    } finally {
      setBusy(null);
    }
  };

  const payBill = (b: BillOccurrence) =>
    Alert.alert(`Mark ${b.billName} paid?`, `Records ${money(b.remainingAmount, b.currency)} paid today as an expense. For a different amount or date, use the web app.`, [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Mark paid', onPress: () => run(b.id, () => api.bills.pay(b.id, { amount: b.remainingAmount, paidOn: today, accountId: b.accountId ?? everyday, recordTransaction: true })) },
    ]);
  const receive = (i: IncomeOccurrence) =>
    Alert.alert(`Confirm ${i.sourceName}?`, `Records ${money(i.expectedAmount, i.currency)} received today.`, [
      { text: 'Cancel', style: 'cancel' },
      { text: 'Confirm received', onPress: () => run(i.id, () => api.income.receive(i.id, { amount: i.expectedAmount, receivedOn: today, accountId: i.accountId ?? everyday, recordTransaction: true })) },
    ]);

  const renderItem = ({ item }: { item: Item }) => {
    if (item.kind === 'bill') {
      const b = item.bill;
      const open = b.status === 'UPCOMING' || b.status === 'DUE' || b.status === 'OVERDUE';
      return (
        <View style={styles.row}>
          <View style={{ flex: 1, gap: 4 }} accessible accessibilityLabel={`${b.billName}, ${BILL_LABEL[b.status]}, ${money(open ? b.remainingAmount : b.amount, b.currency)}`}>
            <Text style={[text.body, { fontWeight: '500' }]}>{b.billName}</Text>
            <Badge label={BILL_LABEL[b.status]} />
          </View>
          <Text style={[text.body, { fontVariant: ['tabular-nums'] }]}>{money(open ? b.remainingAmount : b.amount, b.currency)}</Text>
          {open && b.dueDate <= today && <Button variant="secondary" label="Mark paid" loading={busy === b.id} onPress={() => payBill(b)} />}
        </View>
      );
    }
    const i = item.income;
    return (
      <View style={styles.row}>
        <View style={{ flex: 1, gap: 4 }} accessible accessibilityLabel={`${i.sourceName}, payday, ${i.status === 'RECEIVED' ? 'received' : 'expected'}, ${money(i.receivedAmount ?? i.expectedAmount, i.currency)}`}>
          <Text style={[text.body, { fontWeight: '500' }]}>{i.sourceName}</Text>
          <Badge label={i.status === 'RECEIVED' ? 'Received' : i.status === 'MISSED' ? 'Didn’t arrive' : 'Expected payday'} />
        </View>
        <Text style={[text.body, { fontVariant: ['tabular-nums'], color: theme.colors.success }]}>+{money(i.receivedAmount ?? i.expectedAmount, i.currency)}</Text>
        {i.status === 'EXPECTED' && i.expectedDate <= today && <Button variant="secondary" label="Received" loading={busy === i.id} onPress={() => receive(i)} />}
      </View>
    );
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.colors.background }} edges={['top', 'left', 'right']}>
      <SectionList
        sections={sections}
        keyExtractor={(it) => (it.kind === 'bill' ? it.bill.id : it.income.id)}
        renderItem={renderItem}
        renderSectionHeader={({ section }) => (
          <Text style={styles.day} accessibilityRole="header">
            {section.title === today ? 'Today' : formatDate(section.title, locale, { weekday: 'long', month: 'long', day: 'numeric' })}
          </Text>
        )}
        contentContainerStyle={{ padding: theme.spacing[5] }}
        refreshControl={<RefreshControl refreshing={isRefetching} onRefresh={() => void refetch()} />}
        ListHeaderComponent={
          <View style={{ gap: theme.spacing[2] }}>
            <Text style={text.title} accessibilityRole="header">Calendar</Text>
            <Text style={text.muted}>Bills and paydays for the next 30 days.</Text>
            {isLoading && <ActivityIndicator accessibilityLabel="Loading calendar" />}
            {error && <Text style={text.body}>We couldn’t load your calendar. Pull down to try again.</Text>}
          </View>
        }
        ListEmptyComponent={!isLoading && !error ? <Text style={[text.muted, { marginTop: 12 }]}>No bills or paydays coming up. Add them on the web app.</Text> : undefined}
        stickySectionHeadersEnabled={false}
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  day: { ...text.muted, fontWeight: '600', marginTop: theme.spacing[5], marginBottom: theme.spacing[1] },
  row: { flexDirection: 'row', alignItems: 'center', gap: theme.spacing[3], paddingVertical: theme.spacing[2], borderBottomWidth: 1, borderBottomColor: theme.colors.border },
});
