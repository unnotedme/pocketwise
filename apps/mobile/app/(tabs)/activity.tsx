import { relativeDay, type Transaction } from '@pocketwise/types';
import { useState } from 'react';
import { useRouter } from 'expo-router';
import { ActivityIndicator, FlatList, Pressable, RefreshControl, StyleSheet, Text, View } from 'react-native';
import { SafeAreaView } from 'react-native-safe-area-context';
import { Badge, Button } from '@/components/ui';
import { money, useCategories, useLocale, useToday, useTransactionsPage } from '@/lib/finance';
import { text, theme } from '@/theme';

export default function ActivityScreen() {
  const router = useRouter();
  const [page, setPage] = useState(0);
  const { data, isLoading, error, refetch, isRefetching } = useTransactionsPage(page);
  const { data: categories = [] } = useCategories();
  const names = new Map(categories.map((c) => [c.id, c.name]));
  const today = useToday();
  const locale = useLocale();

  const renderItem = ({ item: t }: { item: Transaction }) => {
    const sign = t.direction === 'CREDIT' ? '+' : '';
    const label = t.direction === 'TRANSFER' ? 'Transfer' : (t.categoryId && names.get(t.categoryId)) || 'Uncategorized';
    return (
      <Pressable
        style={styles.row}
        disabled={!t.editable}
        onPress={() => router.push({ pathname: '/transaction/[id]', params: { id: t.id } })}
        accessibilityRole={t.editable ? 'button' : undefined}
        accessibilityHint={t.editable ? 'Edit or delete' : undefined}
        accessibilityLabel={`${t.description}, ${label}, ${relativeDay(t.transactionDate, today, locale)}, ${sign}${money(t.amount, t.currency)}${t.status === 'PENDING' ? ', pending' : ''}`}
      >
        <View style={{ flex: 1, gap: 2 }}>
          <Text style={[text.body, { fontWeight: '500' }]} numberOfLines={1}>{t.description}</Text>
          <Text style={text.muted}>{label} · {relativeDay(t.transactionDate, today, locale)}</Text>
          <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: 6 }}>
            {t.link && <Badge label={t.link.type === 'BILL_PAYMENT' ? 'Bill payment' : 'Payday'} />}
            {t.status === 'PENDING' && <Badge label="Pending" />}
            {t.fromBank && t.editable && <Badge label={t.bankMatched ? 'Confirmed by bank' : 'From bank'} />}
          </View>
        </View>
        <Text style={[text.body, { fontWeight: '600', fontVariant: ['tabular-nums'] }, t.direction === 'CREDIT' && { color: theme.colors.success }]}>
          {sign}{money(t.amount, t.currency)}
        </Text>
      </Pressable>
    );
  };

  return (
    <SafeAreaView style={{ flex: 1, backgroundColor: theme.colors.background }} edges={['left', 'right']}>
      <FlatList
        data={data?.items ?? []}
        keyExtractor={(t) => t.id}
        renderItem={renderItem}
        contentContainerStyle={styles.content}
        ItemSeparatorComponent={() => <View style={styles.sep} />}
        refreshControl={<RefreshControl refreshing={isRefetching} onRefresh={() => void refetch()} />}
        ListHeaderComponent={
          <View style={{ gap: theme.spacing[2], marginBottom: theme.spacing[3] }}>
            {isLoading && <ActivityIndicator accessibilityLabel="Loading transactions" />}
            {error && <Text style={text.body}>We couldn’t load your transactions. Pull down to try again.</Text>}
          </View>
        }
        ListEmptyComponent={!isLoading && !error ? <Text style={text.muted}>Nothing recorded yet. Use the Add tab to record an expense.</Text> : undefined}
        ListFooterComponent={
          data && data.totalPages > 1 ? (
            <View style={styles.pager}>
              <View style={{ flex: 1 }}><Button variant="secondary" label="Newer" disabled={page === 0} onPress={() => setPage(page - 1)} /></View>
              <View style={{ flex: 1 }}><Button variant="secondary" label="Older" disabled={page + 1 >= data.totalPages} onPress={() => setPage(page + 1)} /></View>
            </View>
          ) : undefined
        }
      />
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  content: { padding: theme.spacing[5] },
  row: { flexDirection: 'row', alignItems: 'center', gap: theme.spacing[3], paddingVertical: theme.spacing[3] },
  sep: { height: 1, backgroundColor: theme.colors.border },
  pager: { flexDirection: 'row', gap: theme.spacing[3], marginTop: theme.spacing[4] },
});
