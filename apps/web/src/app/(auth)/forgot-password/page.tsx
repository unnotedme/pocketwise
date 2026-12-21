'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { forgotPasswordSchema, type ForgotPasswordInput } from '@pocketwise/validation';
import Link from 'next/link';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';

export default function ForgotPasswordPage() {
  const [sent, setSent] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<ForgotPasswordInput>({
    resolver: zodResolver(forgotPasswordSchema),
  });

  return (
    <>
      <h1 className="text-2xl">Reset your password</h1>
      {sent ? (
        <div className="mt-4 flex flex-col gap-4">
          <Alert tone="success" title="Check your inbox">
            If an account exists for that email, we&apos;ve sent a link to reset your password. It&apos;s valid for one hour.
          </Alert>
          <Link href="/login" className="text-center text-sm font-medium text-primary underline underline-offset-4 hover:decoration-2">Back to sign in</Link>
        </div>
      ) : (
        <>
          <p className="mb-6 mt-1 text-text-secondary">Enter your email and we&apos;ll send you a reset link.</p>
          <form
            noValidate
            className="flex flex-col gap-4"
            onSubmit={handleSubmit(async ({ email }) => {
              setFormError(null);
              try {
                await api.auth.forgotPassword(forgotPasswordSchema.parse({ email }).email);
                setSent(true);
              } catch (e) {
                setFormError(applyApiError(e));
              }
            })}
          >
            {formError && <Alert tone="error">{formError}</Alert>}
            <Field label="Email" error={errors.email?.message}>
              <Input type="email" autoComplete="email" {...register('email')} />
            </Field>
            <Button type="submit" size="lg" loading={isSubmitting}>Send reset link</Button>
            <Link href="/login" className="text-center text-sm text-primary underline underline-offset-4 hover:decoration-2">Back to sign in</Link>
          </form>
        </>
      )}
    </>
  );
}
