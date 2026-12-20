import { zodResolver } from '@hookform/resolvers/zod';
import { PASSWORD_MIN, registerSchema, type RegisterInput } from '@pocketwise/validation';
import { Link } from 'expo-router';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Pressable, Text, View } from 'react-native';
import { Button, Card, FormError, Screen, TextField } from '@/components/ui';
import { useAuth } from '@/lib/auth';
import { errorMessage } from '@/lib/errors';
import { text, theme } from '@/theme';

export default function RegisterScreen() {
  const { register } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, formState: { errors, isSubmitting } } = useForm<RegisterInput>({
    resolver: zodResolver(registerSchema),
    defaultValues: { displayName: '', email: '', password: '', acceptTerms: false as unknown as true },
  });

  return (
    <Screen>
      <Text style={[text.title, { marginTop: theme.spacing[6] }]} accessibilityRole="header">Create your account</Text>
      <Text style={text.muted}>It takes about a minute. No bank connection needed.</Text>
      <Card>
        <View style={{ gap: 16 }}>
          <FormError message={formError} />
          <Controller control={control} name="displayName" render={({ field }) => (
            <TextField label="What should we call you?" value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} autoComplete="given-name" error={errors.displayName?.message} />
          )} />
          <Controller control={control} name="email" render={({ field }) => (
            <TextField label="Email" value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} autoCapitalize="none" keyboardType="email-address" autoComplete="email" error={errors.email?.message} />
          )} />
          <Controller control={control} name="password" render={({ field }) => (
            <TextField label="Password" value={field.value} onChangeText={field.onChange} onBlur={field.onBlur} secureTextEntry autoComplete="new-password" textContentType="newPassword" hint={`At least ${PASSWORD_MIN} characters.`} error={errors.password?.message} />
          )} />
          <Controller control={control} name="acceptTerms" render={({ field }) => (
            <Pressable
              accessibilityRole="checkbox"
              accessibilityState={{ checked: Boolean(field.value) }}
              accessibilityLabel="I agree to the Terms and Privacy Policy"
              onPress={() => field.onChange(!field.value)}
              style={{ flexDirection: 'row', gap: 12, alignItems: 'center', minHeight: 44 }}
            >
              <View style={{ width: 22, height: 22, borderRadius: 6, borderWidth: 2, borderColor: theme.colors.primary, backgroundColor: field.value ? theme.colors.primary : 'transparent' }} />
              <Text style={[text.body, { flex: 1 }]}>I agree to the Terms and Privacy Policy</Text>
            </Pressable>
          )} />
          {errors.acceptTerms && <Text style={text.error}>{errors.acceptTerms.message}</Text>}
          <Button
            label="Create account"
            loading={isSubmitting}
            onPress={handleSubmit(async (values) => {
              setFormError(null);
              try {
                const parsed = registerSchema.parse(values);
                await register({ ...parsed, timezone: Intl.DateTimeFormat().resolvedOptions().timeZone });
              } catch (e) {
                setFormError(errorMessage(e));
              }
            })}
          />
        </View>
      </Card>
      <Link href="/login" style={{ color: theme.colors.primary, padding: 8, textAlign: 'center' }}>Already have an account? Sign in</Link>
    </Screen>
  );
}
