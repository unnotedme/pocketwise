'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import {
  changePasswordSchema,
  deleteAccountSchema,
  deleteAccountWithoutPasswordSchema,
  type ChangePasswordInput,
  type DeleteAccountInput,
} from '@pocketwise/validation';
import { useRouter } from 'next/navigation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Dialog, DialogClose, DialogContent, DialogTrigger } from '@/components/ui/dialog';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { applyApiError } from '@/lib/form-errors';

export function ChangePasswordForm() {
  const { setUser } = useAuth();
  const [message, setMessage] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const { register, handleSubmit, reset, formState: { errors, isSubmitting } } = useForm<ChangePasswordInput>({
    resolver: zodResolver(changePasswordSchema),
  });
  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (values) => {
        setMessage(null);
        try {
          const res = await api.users.changePassword(values);
          setUser(res.user);
          reset({ currentPassword: '', newPassword: '' });
          setMessage({ tone: 'success', text: 'Password updated. Other devices have been signed out.' });
        } catch (e) {
          setMessage({ tone: 'error', text: applyApiError(e) });
        }
      })}
    >
      {message && <Alert tone={message.tone}>{message.text}</Alert>}
      <Field label="Current password" error={errors.currentPassword?.message}>
        <Input type="password" autoComplete="current-password" {...register('currentPassword')} />
      </Field>
      <Field label="New password" error={errors.newPassword?.message} hint="At least 10 characters.">
        <Input type="password" autoComplete="new-password" {...register('newPassword')} />
      </Field>
      <div><Button type="submit" variant="outline" loading={isSubmitting}>Update password</Button></div>
    </form>
  );
}

export function DeleteAccountDialog() {
  const router = useRouter();
  const { logout, user } = useAuth();
  const hasPassword = user?.hasPassword ?? true;
  const [error, setError] = useState<string | null>(null);
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<DeleteAccountInput>({
    // Google/Apple-only accounts have no password to check: typing DELETE is the confirmation.
    resolver: zodResolver(hasPassword ? deleteAccountSchema : deleteAccountWithoutPasswordSchema) as never,
  });
  return (
    <Dialog>
      <DialogTrigger asChild>
        <Button variant="danger">Delete my account</Button>
      </DialogTrigger>
      <DialogContent
        title="Delete your account?"
        description="This signs you out everywhere and permanently removes your personal information. This can't be undone."
      >
        <form
          noValidate
          className="flex flex-col gap-4"
          onSubmit={handleSubmit(async ({ password }) => {
            setError(null);
            try {
              await api.users.deleteAccount(hasPassword ? password : null);
              await logout().catch(() => undefined);
              router.replace('/');
            } catch (e) {
              setError(applyApiError(e));
            }
          })}
        >
          {error && <Alert tone="error">{error}</Alert>}
          {hasPassword && (
            <Field label="Password" error={errors.password?.message}>
              <Input type="password" autoComplete="current-password" {...register('password')} />
            </Field>
          )}
          <Field label='Type "DELETE" to confirm' error={errors.confirmation?.message}>
            <Input autoComplete="off" {...register('confirmation')} />
          </Field>
          <div className="flex justify-end gap-2">
            <DialogClose asChild><Button type="button" variant="ghost">Keep my account</Button></DialogClose>
            <Button type="submit" variant="danger" loading={isSubmitting}>Delete permanently</Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
