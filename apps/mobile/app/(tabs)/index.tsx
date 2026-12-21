import { formatDate, relativeDay } from '@pocketwise/types';
import { useRouter } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Pressable, RefreshControl, ScrollView, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Badge, Card } from '@/components/ui';
import { useAuth } from '@/lib/auth';
import { money, useDashboard, useLocale } from '@/lib/finance';
import { greeting } from '@/lib/greeting';
import { MIN_TOUCH, text, theme } from '@/theme';
import { BankStatusCard } from '@/components/bank/bank-status';
import { NotificationBell } from '@/components/notifications/notification-bell';

export default function HomeScreen() {
  const { user } = useAuth();
  const locale = useLocale();
  const router = useRouter();
  const { data, isLoading, error, refetch, isRefetching } = useDashboard();
  const [showMath, setShowMath] = useState(false);
  if (!user) return null;
  const a = data?.availableToSpend;
  const c = data?.currency ?? user.defaultCurrency;

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.colors.background }} edges={['left', 'right']}>
      <ScrollView
        contentContainerStyle={styles.content}
        refreshControl={<RefreshControl refreshing={isRefetching} onRefresh={() => void refetch()} />}
      >
        <View style={styles.titleRow}>
          <Text style={[text.title, { flex: 1 }]} accessibilityRole="header">{greeting(user.timezone)}, {user.displayName.split(' ')[0]}</Text>
          <NotificationBell />
        </View>
        {!user.emailVerified && (
          <Card>
            <Text style={text.heading}>Please confirm your email</Text>
            <Text style={text.muted}>We sent a link to {user.email}. Confirming keeps your account recoverable.</Text>
          </Card>
        )}
        {isLoading && <ActivityIndicator accessibilityLabel="Loading your dashboard" />}
        {error && <Card><Text style={text.body}>We couldn’t load your dashboard. Pull down to try again.</Text></Card>}

        {data && a && (
          <>
            {data.otherCurrenciesExcluded && (
              <Text style={text.muted}>Amounts in other currencies aren’t included in these totals.</Text>
            )}
            <Card>
              <Text style={text.muted}>Available to spend</Text>
              {a.amount === null ? (
                <>
                  <Text style={text.heading}>Add an account to see this</Text>
                  <Text style={text.muted}>It starts from the balance of your everyday accounts. Accounts can be added or connected on the web app for now.</Text>
                </>
              ) : (
                <>
                  <Text style={styles.big} accessibilityLabel={`Available to spend ${money(a.amount, c)}`}>{money(a.amount, c)}</Text>
                  <Text style={text.muted}>
                    {a.basis === 'NEXT_PAYDAY' && a.nextPayday
                      ? `Estimate until your next payday (${formatDate(a.nextPayday.date, locale, { month: 'short', day: 'numeric' })})`
                      : 'Estimate until the end of the month'}
                  </Text>
                  <Pressable
                    accessibilityRole="button"
                    accessibilityState={{ expanded: showMath }}
                    onPress={() => setShowMath((s) => !s)}
                    style={styles.link}
                  >
                    <Text style={styles.linkText}>How is this calculated?</Text>
                  </Pressable>
                  {showMath && (
                    <View style={styles.math}>
                      <Row label="Balance of accounts you count" value={money(a.includedBalance, c)} />
                      <Row label={`Unpaid bills due through ${formatDate(a.billsThrough, locale, { month: 'short', day: 'numeric' })} (${a.billCount})`} value={`−${money(a.billsDue, c)}`} />
                      <Row label="Planned savings for your goals" value={`−${money(a.plannedSavings, c)}`} />
                      <Row label="Available to spend" value={money(a.amount, c)} bold />
                      <Text style={text.muted}>
                        Expected income isn’t added until you confirm it arrived. Balances from connected banks are as
                        of their last sync.
                      </Text>
                    </View>
                  )}
                </>
              )}
            </Card>

            <BankStatusCard />

            <View style={styles.pair}>
              <Card style={{ flex: 1 }}>
                <Text style={text.muted}>In your accounts</Text>
                <Text style={text.heading}>{money(data.balances.total, c)}</Text>
              </Card>
              <Card style={{ flex: 1 }}>
                <Text style={text.muted}>Next payday</Text>
                <Text style={text.heading}>{a.nextPayday ? relativeDay(a.nextPayday.date, data.today, locale) : 'None set'}</Text>
              </Card>
            </View>

            <Card>
              <Text style={text.heading} accessibilityRole="header">This month</Text>
              <Row label="Spent" value={money(data.month.spent, c)} />
              <Row label="Income received" value={money(data.month.incomeReceived, c)} />
              <Row label="Bills paid" value={`${money(data.month.billsPaid, c)} of ${money(data.month.billsTotal, c)}`} />
            </Card>

            <Card>
              <Text style={text.heading} accessibilityRole="header">Coming up</Text>
              {data.upcomingBills.length === 0 && data.upcomingIncome.length === 0 ? (
                <Text style={text.muted}>Nothing due in the next two weeks.</Text>
              ) : (
                <>
                  {data.upcomingBills.slice(0, 4).map((b) => (
                    <Row key={b.id} label={`${b.billName} · ${relativeDay(b.dueDate, data.today, locale)}`} value={money(b.remainingAmount, b.currency)} badge={b.status === 'OVERDUE' ? 'Past due' : undefined} />
                  ))}
                  {data.upcomingIncome.slice(0, 2).map((i) => (
                    <Row key={i.id} label={`${i.sourceName} · ${relativeDay(i.expectedDate, data.today, locale)}`} value={`+${money(i.expectedAmount, i.currency)}`} badge="Expected" />
                  ))}
                </>
              )}
              <Pressable accessibilityRole="link" onPress={() => router.push('/calendar')} style={styles.link}>
                <Text style={styles.linkText}>Open calendar</Text>
              </Pressable>
            </Card>
          </>
        )}
      </ScrollView>
    </SafeAreaView>
  );
}

function Row({ label, value, bold, badge }: { label: string; value: string; bold?: boolean; badge?: string }) {
  return (
    <View style={styles.row} accessible accessibilityLabel={`${label}${badge ? `, ${badge}` : ''}: ${value}`}>
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={[text.body, bold && { fontWeight: '600' }]}>{label}</Text>
        {badge && <Badge label={badge} />}
      </View>
      <Text style={[text.body, { fontVariant: ['tabular-nums'] }, bold && { fontWeight: '600' }]}>{value}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  titleRow: { flexDirection: 'row', alignItems: 'center', gap: 8 },
  content: { padding: theme.spacing[5], gap: theme.spacing[4] },
  big: { fontSize: 36, lineHeight: 44, fontWeight: '600', color: theme.colors.textPrimary, fontVariant: ['tabular-nums'] },
  pair: { flexDirection: 'row', gap: theme.spacing[3] },
  row: { flexDirection: 'row', alignItems: 'center', gap: theme.spacing[3], paddingVertical: 6 },
  link: { minHeight: MIN_TOUCH, justifyContent: 'center' },
  linkText: { color: theme.colors.primary, fontWeight: '600' },
  math: { gap: 2, borderTopWidth: 1, borderTopColor: theme.colors.border, paddingTop: theme.spacing[2] },
});
