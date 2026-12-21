import { Ionicons } from '@expo/vector-icons';
import { Redirect, Tabs, router } from 'expo-router';
import { Pressable } from 'react-native';
import { useAuth } from '@/lib/auth';
import { theme } from '@/theme';

type IconName = keyof typeof Ionicons.glyphMap;

const tabs: { name: string; title: string; icon: IconName }[] = [
  { name: 'index', title: 'Home', icon: 'home-outline' },
  { name: 'activity', title: 'Activity', icon: 'swap-vertical-outline' },
  { name: 'add', title: 'Add', icon: 'add-circle-outline' },
  { name: 'calendar', title: 'Calendar', icon: 'calendar-outline' },
  { name: 'plan', title: 'Plan', icon: 'pie-chart-outline' },
  { name: 'household', title: 'Household', icon: 'people-outline' },
];

export default function TabsLayout() {
  const { status, user } = useAuth();
  if (status === 'anonymous') return <Redirect href="/login" />;
  if (status === 'authenticated' && user && !user.onboardingCompleted) return <Redirect href="/onboarding" />;

  return (
    <Tabs
      screenOptions={{
        tabBarActiveTintColor: theme.colors.primary,
        tabBarInactiveTintColor: theme.colors.textSecondary,
        tabBarStyle: { backgroundColor: theme.colors.surface, borderTopColor: theme.colors.border },
        headerStyle: { backgroundColor: theme.colors.background },
        headerShadowVisible: false,
        headerTitleStyle: { color: theme.colors.textPrimary, fontWeight: '600' },
        headerRight: () => (
          <Pressable
            onPress={() => router.push('/profile')}
            accessibilityRole="button"
            accessibilityLabel="Profile and settings"
            style={{ padding: 10, marginRight: 6 }}
          >
            <Ionicons name="person-circle-outline" size={28} color={theme.colors.primary} />
          </Pressable>
        ),
      }}
    >
      {tabs.map((t) => (
        <Tabs.Screen
          key={t.name}
          name={t.name}
          options={{
            title: t.title,
            tabBarAccessibilityLabel: t.title,
            tabBarIcon: ({ color, size }) => <Ionicons name={t.icon} color={color as string} size={t.name === 'add' ? size + 6 : size} />,
          }}
        />
      ))}
    </Tabs>
  );
}
