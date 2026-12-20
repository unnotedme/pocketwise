import { Link } from 'expo-router';
import { Text, View } from 'react-native';
import { LoginForm } from '@/components/login-form';
import { Card, Screen } from '@/components/ui';
import { useAuth } from '@/lib/auth';
import { text, theme } from '@/theme';

export default function LoginScreen() {
  const { login } = useAuth();
  return (
    <Screen>
      <View style={{ marginTop: theme.spacing[8], gap: theme.spacing[1] }}>
        <Text style={[text.heading, { color: theme.colors.primary }]}>Pocketwise</Text>
        <Text style={text.title} accessibilityRole="header">Welcome back</Text>
        <Text style={text.muted}>Sign in to see where your money stands.</Text>
      </View>
      <Card>
        <LoginForm onSubmit={login} />
      </Card>
      <View style={{ alignItems: 'center', gap: theme.spacing[3] }}>
        <Link href="/forgot-password" style={{ color: theme.colors.primary, padding: 8 }}>Forgot your password?</Link>
        <Link href="/register" style={{ color: theme.colors.primary, padding: 8, fontWeight: '600' }}>New to Pocketwise? Create an account</Link>
      </View>
    </Screen>
  );
}
