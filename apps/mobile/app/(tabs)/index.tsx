import { Text } from 'react-native';
import { Badge, Card, Screen } from '@/components/ui';
import { useAuth } from '@/lib/auth';
import { greeting } from '@/lib/greeting';
import { text } from '@/theme';

export default function HomeScreen() {
  const { user } = useAuth();
  if (!user) return null;
  return (
    <Screen>
      <Text style={text.title} accessibilityRole="header">{greeting(user.timezone)}, {user.displayName.split(' ')[0]}</Text>
      {!user.emailVerified && (
        <Card>
          <Text style={text.heading}>Please confirm your email</Text>
          <Text style={text.muted}>We sent a link to {user.email}. Confirming keeps your account recoverable.</Text>
        </Card>
      )}
      <Card>
        <Badge label="Coming in the next release" />
        <Text style={text.heading}>Your dashboard is ready for your numbers</Text>
        <Text style={text.muted}>
          Income, bills and expenses arrive in the next Pocketwise release. Until then there&apos;s nothing to calculate —
          and we&apos;d rather show nothing than show a guess. Amounts will appear in {user.defaultCurrency}.
        </Text>
      </Card>
    </Screen>
  );
}
