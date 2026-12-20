'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { resetPasswordSchema, type ResetPasswordInput } from '@pocketwise/validation';
import Link from 'next/link';
import { useRouter, useSearchParams } from 'next/navigation';
import { Suspense, useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';

function ResetContent() {
  const token = useSearchParams().get('token');
  const router = useRouter();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<ResetPasswordInput>({
    resolver: zodResolver(resetPasswordSchema),
  });

  if (!token) {
    return (
      <Alert tone="error" title="This link is incomplete">
        Open the link from your email again, or <Link href="/forgot-password" className="underline">request a new one</Link>.
      </Alert>
    );
  }

  return (
    <>
      <h1 className="text-2xl">Choose a new password</h1>
      <p className="mb-6 mt-1 text-text-secondary">You&apos;ll be signed out on your other devices.</p>
      <form
        noValidate
        className="flex flex-col gap-4"
        onSubmit={handleSubmit(async ({ newPassword }) => {
          setFormError(null);
          try {
            await api.auth.resetPassword(token, newPassword);
            router.replace('/login?reset=1');
          } catch (e) {
            setFormError(applyApiError(e));
          }
        })}
      >
        {formError && <Alert tone="error">{formError}</Alert>}
        <Field label="New password" error={errors.newPassword?.message}>
          <Input type="password" autoComplete="new-password" {...register('newPassword')} />
        </Field>
        <Field label="Confirm new password" error={errors.confirmPassword?.message}>
          <Input type="password" autoComplete="new-password" {...register('confirmPassword')} />
        </Field>
        <Button type="submit" size="lg" loading={isSubmitting}>Update password</Button>
      </form>
    </>
  );
}

export default function ResetPasswordPage() {
  return (
    <Suspense>
      <ResetContent />
    </Suspense>
  );
}
