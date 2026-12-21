import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import * as Notifications from 'expo-notifications';
import { router, Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { useEffect, useState } from 'react';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { AuthProvider } from '@/lib/auth';
import { mobileRoute, safeLink } from '@/lib/push';
import { theme } from '@/theme';

export default function RootLayout() {
  useEffect(() => {
    // Tapping a reminder opens the matching screen (app paths only).
    const sub = Notifications.addNotificationResponseReceivedListener((response) => {
      router.push(mobileRoute(safeLink(response.notification.request.content.data?.link)));
    });
    return () => sub.remove();
  }, []);
  const [queryClient] = useState(() => new QueryClient({ defaultOptions: { queries: { retry: 1, staleTime: 30_000 } } }));
  return (
    <SafeAreaProvider>
      <QueryClientProvider client={queryClient}>
        <AuthProvider>
          <StatusBar style="dark" />
          <Stack
            screenOptions={{
              headerShown: false,
              contentStyle: { backgroundColor: theme.colors.background },
            }}
          >
            <Stack.Screen name="profile" options={{ headerShown: true, title: 'Profile & settings', headerTintColor: theme.colors.primary }} />
            <Stack.Screen name="accounts" options={{ headerShown: true, title: 'Accounts', headerTintColor: theme.colors.primary }} />
            <Stack.Screen name="transaction/[id]" options={{ headerShown: true, title: 'Transaction', headerTintColor: theme.colors.primary }} />
            <Stack.Screen name="reports" options={{ headerShown: true, title: 'Reports', headerTintColor: theme.colors.primary }} />
            <Stack.Screen name="notifications" options={{ headerShown: true, title: 'Notifications', headerTintColor: theme.colors.primary }} />
            <Stack.Screen name="notification-settings" options={{ headerShown: true, title: 'Reminder settings', headerTintColor: theme.colors.primary }} />
          </Stack>
        </AuthProvider>
      </QueryClientProvider>
    </SafeAreaProvider>
  );
}
