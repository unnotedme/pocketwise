import { relativeTime, type AppNotification } from '@pocketwise/types';
import { useRouter } from 'expo-router';
import { ActivityIndicator, Pressable, Text, View } from 'react-native';
import { Button, Card, Screen } from '@/components/ui';
import { useMarkRead, useNotificationList } from '@/lib/notifications';
import { mobileRoute } from '@/lib/push';
import { text, theme } from '@/theme';

function Item({ n, onPress }: { n: AppNotification; onPress: () => void }) {
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={`${n.read ? '' : 'Unread. '}${n.title}. ${n.body}. ${relativeTime(n.createdAt)}`}
      onPress={onPress}
      style={{
        flexDirection: 'row',
        gap: 12,
        paddingVertical: 14,
        borderBottomWidth: 1,
        borderBottomColor: theme.colors.border,
      }}
    >
      <View
        style={{
          width: 10,
          height: 10,
          marginTop: 7,
          borderRadius: 5,
          backgroundColor: n.read ? 'transparent' : theme.colors.primary,
        }}
      />
      <View style={{ flex: 1, gap: 2 }}>
        <Text style={[text.body, { fontWeight: '600' }]}>{n.title}</Text>
        <Text style={text.muted}>{n.body}</Text>
        <Text style={text.muted}>{relativeTime(n.createdAt)}</Text>
      </View>
    </Pressable>
  );
}

export default function NotificationsScreen() {
  const router = useRouter();
  const { data, isLoading, error } = useNotificationList();
  const markRead = useMarkRead();

  return (
    <Screen underHeader>
      {isLoading && <ActivityIndicator accessibilityLabel="Loading notifications" />}
      {error && (
        <Card>
          <Text style={text.body}>Notifications couldn’t be loaded. Please try again in a moment.</Text>
        </Card>
      )}
      {data && data.items.length === 0 && (
        <Card>
          <Text style={text.heading}>No notifications yet</Text>
          <Text style={text.muted}>
            Pocketwise checks a few times a day and lets you know when a bill is coming up, payday arrives or a budget
            needs a look.
          </Text>
        </Card>
      )}
      {data && data.items.length > 0 && (
        <Card style={{ paddingVertical: 4 }}>
          {data.items.map((n) => (
            <Item
              key={n.id}
              n={n}
              onPress={() => {
                if (!n.read) markRead.mutate(n.id);
                const route = mobileRoute(n.link);
                if (route !== '/notifications') router.push(route);
              }}
            />
          ))}
        </Card>
      )}
      {data && data.unreadCount > 0 && (
        <Button label="Mark all as read" variant="secondary" onPress={() => markRead.mutate('all')} />
      )}
      <Button label="Reminder settings" variant="ghost" onPress={() => router.push('/notification-settings')} />
    </Screen>
  );
}
