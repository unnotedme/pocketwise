'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { RegisterRequest, User } from '@pocketwise/types';
import { DEFAULT_TIMEZONE, PASSWORD_MIN, registerSchema, type RegisterInput } from '@pocketwise/validation';
import Link from 'next/link';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { applyApiError } from '@/lib/form-errors';

function browserTimezone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || DEFAULT_TIMEZONE;
  } catch {
    return DEFAULT_TIMEZONE;
  }
}

export function RegisterForm({ onSubmit, onSuccess }: {
  onSubmit: (values: RegisterRequest) => Promise<User>;
  onSuccess: (user: User) => void;
}) {
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<RegisterInput>({
    resolver: zodResolver(registerSchema),
    defaultValues: { displayName: '', email: '', password: '', acceptTerms: false as unknown as true },
  });

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (values) => {
        setFormError(null);
        const parsed = registerSchema.parse(values);
        try {
          onSuccess(await onSubmit({ ...parsed, timezone: browserTimezone() }));
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <Field label="What should we call you?" error={errors.displayName?.message}>
        <Input autoComplete="given-name" {...register('displayName')} />
      </Field>
      <Field label="Email" error={errors.email?.message}>
        <Input type="email" autoComplete="email" inputMode="email" {...register('email')} />
      </Field>
      <Field label="Password" error={errors.password?.message} hint={`At least ${PASSWORD_MIN} characters. A short phrase works well.`}>
        <Input type="password" autoComplete="new-password" {...register('password')} />
      </Field>
      <div className="flex flex-col gap-1.5">
        <label className="flex items-start gap-3 text-sm">
          <input
            type="checkbox"
            className="mt-0.5 h-5 w-5 shrink-0 accent-primary"
            aria-invalid={errors.acceptTerms ? true : undefined}
            aria-describedby={errors.acceptTerms ? 'terms-error' : undefined}
            {...register('acceptTerms')}
          />
          <span>
            I agree to the <Link href="/legal/terms" className="text-primary underline">Terms</Link> and{' '}
            <Link href="/legal/privacy" className="text-primary underline">Privacy Policy</Link>.
          </span>
        </label>
        {errors.acceptTerms && (
          <p id="terms-error" className="text-sm text-danger-strong">{errors.acceptTerms.message}</p>
        )}
      </div>
      <Button type="submit" size="lg" loading={isSubmitting}>
        Create account
      </Button>
    </form>
  );
}
