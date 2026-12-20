import { zodResolver } from '@hookform/resolvers/zod';
import { loginSchema, type LoginInput } from '@pocketwise/validation';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { View } from 'react-native';
import { errorMessage } from '@/lib/errors';
import { Button, FormError, TextField } from './ui';

export function LoginForm({ onSubmit }: { onSubmit: (values: { email: string; password: string }) => Promise<unknown> }) {
  const [formError, setFormError] = useState<string | null>(null);
  const { control, handleSubmit, formState: { errors, isSubmitting } } = useForm<LoginInput>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
  });
  return (
    <View style={{ gap: 16 }}>
      <FormError message={formError} />
      <Controller
        control={control}
        name="email"
        render={({ field }) => (
          <TextField
            label="Email"
            value={field.value}
            onChangeText={field.onChange}
            onBlur={field.onBlur}
            autoCapitalize="none"
            autoComplete="email"
            keyboardType="email-address"
            textContentType="emailAddress"
            error={errors.email?.message}
          />
        )}
      />
      <Controller
        control={control}
        name="password"
        render={({ field }) => (
          <TextField
            label="Password"
            value={field.value}
            onChangeText={field.onChange}
            onBlur={field.onBlur}
            secureTextEntry
            autoComplete="current-password"
            textContentType="password"
            error={errors.password?.message}
          />
        )}
      />
      <Button
        label="Sign in"
        loading={isSubmitting}
        onPress={handleSubmit(async (values) => {
          setFormError(null);
          try {
            await onSubmit(loginSchema.parse(values));
          } catch (e) {
            setFormError(errorMessage(e));
          }
        })}
      />
    </View>
  );
}
