import { Ionicons } from '@expo/vector-icons';
import { useRouter } from 'expo-router';
import { Pressable, Text, View } from 'react-native';
import { useUnreadCount } from '@/lib/notifications';
import { MIN_TOUCH, theme } from '@/theme';

export function NotificationBell() {
  const router = useRouter();
  const { data: unread = 0 } = useUnreadCount();
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityLabel={unread === 0 ? 'Notifications' : `Notifications, ${unread} unread`}
      onPress={() => router.push('/notifications')}
      style={{ width: MIN_TOUCH, height: MIN_TOUCH, alignItems: 'center', justifyContent: 'center' }}
    >
      <Ionicons name="notifications-outline" size={24} color={theme.colors.textPrimary} />
      {unread > 0 && (
        <View
          importantForAccessibility="no-hide-descendants"
          accessibilityElementsHidden
          style={{
            position: 'absolute',
            top: 4,
            right: 2,
            minWidth: 18,
            paddingHorizontal: 4,
            borderRadius: 9,
            backgroundColor: theme.colors.primary,
          }}
        >
          <Text style={{ color: theme.colors.primaryForeground, fontSize: 11, fontWeight: '600', textAlign: 'center' }}>
            {unread > 99 ? '99+' : unread}
          </Text>
        </View>
      )}
    </Pressable>
  );
}
