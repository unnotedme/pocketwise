'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { User } from '@pocketwise/types';
import { profileSchema, type ProfileInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { CurrencySelect, TimezoneSelect } from './preference-fields';

export function ProfileForm({ user, onSaved }: { user: User; onSaved: (u: User) => void }) {
  const [message, setMessage] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const { register, handleSubmit, setError, formState: { errors, isSubmitting, isDirty }, reset } = useForm<ProfileInput>({
    resolver: zodResolver(profileSchema),
    defaultValues: {
      displayName: user.displayName,
      defaultCurrency: user.defaultCurrency as ProfileInput['defaultCurrency'],
      timezone: user.timezone,
      budgetingMode: user.budgetingMode,
    },
  });

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (values) => {
        setMessage(null);
        try {
          const updated = await api.users.update(profileSchema.parse(values));
          onSaved(updated);
          reset(values);
          setMessage({ tone: 'success', text: 'Your preferences were saved.' });
        } catch (e) {
          setMessage({ tone: 'error', text: applyApiError(e, setError) });
        }
      })}
    >
      {message && <Alert tone={message.tone}>{message.text}</Alert>}
      <Field label="Display name" error={errors.displayName?.message}>
        <Input autoComplete="given-name" {...register('displayName')} />
      </Field>
      <div className="grid gap-4 sm:grid-cols-2">
        <Field label="Default currency" error={errors.defaultCurrency?.message}>
          <CurrencySelect {...register('defaultCurrency')} />
        </Field>
        <Field label="Timezone" error={errors.timezone?.message}>
          <TimezoneSelect {...register('timezone')} />
        </Field>
      </div>
      <Field label="Budgeting style" error={errors.budgetingMode?.message}>
        <Select {...register('budgetingMode')}>
          <option value="PERSONAL">Just me</option>
          <option value="PERSONAL_AND_HOUSEHOLD">Me and my household</option>
        </Select>
      </Field>
      <div>
        <Button type="submit" loading={isSubmitting} disabled={!isDirty}>Save changes</Button>
      </div>
    </form>
  );
}
