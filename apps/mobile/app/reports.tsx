import { chartRoles } from '@pocketwise/design-tokens';
import { monthLabel } from '@pocketwise/types';
import { ActivityIndicator, Text, View } from 'react-native';
import { Card, FormError, Screen } from '@/components/ui';
import { money, useLocale, useReport, useToday } from '@/lib/finance';
import { text, theme } from '@/theme';

/** A horizontal bar whose meaning is always stated in the text beside it. */
function Bar({ value, max, color }: { value: number; max: number; color: string }) {
  return (
    <View style={{ height: 8, borderRadius: 4, backgroundColor: theme.colors.background }} importantForAccessibility="no" accessibilityElementsHidden>
      <View style={{ height: 8, borderRadius: 4, backgroundColor: color, width: `${max > 0 ? Math.max(2, (value / max) * 100) : 0}%` }} />
    </View>
  );
}

export default function ReportsScreen() {
  const locale = useLocale();
  const month = useToday().slice(0, 7);
  const { data, isLoading, error } = useReport(month, 6);

  if (isLoading) return <Screen underHeader><ActivityIndicator accessibilityLabel="Loading reports" /></Screen>;
  if (error || !data) return <Screen underHeader><FormError message="Reports couldn’t be loaded. Please try again." /></Screen>;
  if (!data.hasData) {
    return (
      <Screen underHeader>
        <Card><Text style={text.heading}>Nothing to report yet</Text><Text style={text.muted}>Reports fill in as you add transactions.</Text></Card>
      </Screen>
    );
  }
  const max = Math.max(...data.months.flatMap((m) => [Number(m.income), Number(m.spent)]));
  const fmt = (v: string) => money(v, data.currency);
  const catMax = Math.max(...data.categories.map((c) => Number(c.amount)), 0);

  return (
    <Screen underHeader>
      {data.otherCurrenciesExcluded && <Text style={text.muted}>Reports are in {data.currency}; other currencies aren’t included.</Text>}
      <Card style={{ gap: 12 }}>
        <Text style={text.heading} accessibilityRole="header">Income and spending</Text>
        <View style={{ flexDirection: 'row', gap: 16 }} importantForAccessibility="no-hide-descendants" accessibilityElementsHidden>
          <Text style={text.muted}><Text style={{ color: chartRoles.income }}>●</Text> Income</Text>
          <Text style={text.muted}><Text style={{ color: chartRoles.spending }}>●</Text> Spending</Text>
        </View>
        {data.months.map((m) => (
          <View key={m.month} style={{ gap: 4 }} accessible
            accessibilityLabel={`${monthLabel(m.month, locale, true)}${m.partial ? ' so far' : ''}: income ${fmt(m.income)}, spending ${fmt(m.spent)}`}>
            <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}>
              <Text style={text.body}>{monthLabel(m.month, locale, true)}{m.partial ? ' (so far)' : ''}</Text>
              <Text style={[text.muted, { fontVariant: ['tabular-nums'] }]}>{fmt(m.income)} in · {fmt(m.spent)} out</Text>
            </View>
            <Bar value={Number(m.income)} max={max} color={chartRoles.income} />
            <Bar value={Number(m.spent)} max={max} color={chartRoles.spending} />
          </View>
        ))}
      </Card>
      <Card style={{ gap: 12 }}>
        <Text style={text.heading} accessibilityRole="header">Spending by category, {monthLabel(data.month, locale, true)}</Text>
        {data.categories.length === 0 && <Text style={text.muted}>No spending yet this month.</Text>}
        {data.categories.map((c) => (
          <View key={c.categoryId ?? 'none'} style={{ gap: 4 }} accessible accessibilityLabel={`${c.name}: ${fmt(c.amount)}, ${c.percent} percent`}>
            <View style={{ flexDirection: 'row', justifyContent: 'space-between' }}>
              <Text style={text.body}>{c.name}</Text>
              <Text style={[text.muted, { fontVariant: ['tabular-nums'] }]}>{fmt(c.amount)} · {c.percent}%</Text>
            </View>
            <Bar value={Number(c.amount)} max={catMax} color={theme.colors.primary} />
          </View>
        ))}
      </Card>
      <Card style={{ gap: 6 }}>
        <Text style={text.heading} accessibilityRole="header">Personal and shared</Text>
        <Text style={text.body}>Just you: {fmt(data.ownership.yourPrivate)}</Text>
        <Text style={text.body}>Your shared spending: {fmt(data.ownership.yourShared)}</Text>
        {data.ownership.householdShared !== null && (
          <Text style={text.body}>{data.ownership.householdName ?? 'Household'}, everyone’s shared: {fmt(data.ownership.householdShared)}</Text>
        )}
      </Card>
    </Screen>
  );
}
