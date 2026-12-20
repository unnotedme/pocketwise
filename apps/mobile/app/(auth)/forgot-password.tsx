import { forgotPasswordSchema, fieldErrors } from '@pocketwise/validation';
import { Link } from 'expo-router';
import { useState } from 'react';
import { Text } from 'react-native';
import { Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { api } from '@/lib/api';
import { errorMessage } from '@/lib/errors';
import { text, theme } from '@/theme';

export default function ForgotPasswordScreen() {
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | undefined>();
  const [formError, setFormError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const [loading, setLoading] = useState(false);

  async function submit() {
    const parsed = forgotPasswordSchema.safeParse({ email });
    if (!parsed.success) return setError(fieldErrors(parsed.error).email);
    setError(undefined);
    setFormError(null);
    setLoading(true);
    try {
      await api.auth.forgotPassword(parsed.data.email);
      setSent(true);
    } catch (e) {
      setFormError(errorMessage(e));
    } finally {
      setLoading(false);
    }
  }

  return (
    <Screen>
      <Text style={[text.title, { marginTop: theme.spacing[6] }]} accessibilityRole="header">Reset your password</Text>
      <Card>
        {sent ? (
          <Text style={text.body} accessibilityLiveRegion="polite">
            If an account exists for that email, we&apos;ve sent a reset link. Open it on any device to choose a new password.
          </Text>
        ) : (
          <>
            <FormError message={formError} />
            <TextField label="Email" value={email} onChangeText={setEmail} autoCapitalize="none" keyboardType="email-address" error={error} />
            <Button label="Send reset link" onPress={submit} loading={loading} />
          </>
        )}
      </Card>
      <Link href="/login" style={{ color: theme.colors.primary, padding: 8, textAlign: 'center' }}>Back to sign in</Link>
    </Screen>
  );
}
