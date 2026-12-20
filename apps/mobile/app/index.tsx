import { Redirect } from 'expo-router';
import { ActivityIndicator, View } from 'react-native';
import { useAuth } from '@/lib/auth';
import { theme } from '@/theme';

export default function Index() {
  const { status, user } = useAuth();
  if (status === 'loading') {
    return (
      <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center', backgroundColor: theme.colors.background }}>
        <ActivityIndicator color={theme.colors.primary} accessibilityLabel="Loading" />
      </View>
    );
  }
  if (status === 'anonymous') return <Redirect href="/login" />;
  return <Redirect href={user?.onboardingCompleted ? '/(tabs)' : '/onboarding'} />;
}
