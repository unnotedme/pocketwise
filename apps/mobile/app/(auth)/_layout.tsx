import { Redirect, Stack } from 'expo-router';
import { useAuth } from '@/lib/auth';
import { theme } from '@/theme';

export default function AuthLayout() {
  const { status } = useAuth();
  if (status === 'authenticated') return <Redirect href="/" />;
  return <Stack screenOptions={{ headerShown: false, contentStyle: { backgroundColor: theme.colors.background } }} />;
}
