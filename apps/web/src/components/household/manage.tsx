'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import { formatDate, type Household, type MyHousehold, type ReceivedInvitation } from '@pocketwise/types';
import { householdNameSchema, inviteSchema, type HouseholdNameInput, type InviteInput } from '@pocketwise/validation';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useLocale, useLocalDateOf } from '@/lib/format';
import { financeKeys, useInvalidateFinance } from '@/lib/queries';

/** Every household change returns the new state: seed it, then refresh everything that may depend on it. */
function useApplyHousehold() {
  const client = useQueryClient();
  const invalidate = useInvalidateFinance();
  return async (next: MyHousehold) => {
    client.setQueryData(financeKeys.household, next);
    await invalidate();
  };
}

export function CreateHousehold() {
  const apply = useApplyHousehold();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<HouseholdNameInput>({
    resolver: zodResolver(householdNameSchema),
    defaultValues: { name: '' },
  });
  return (
    <Card>
      <CardHeader>
        <CardTitle>Start a household</CardTitle>
        <CardDescription>
          Share bills, budgets and goals with a partner or roommates. Everything you’ve entered stays private
          unless you choose to share it.
        </CardDescription>
      </CardHeader>
      <form
        noValidate
        className="flex flex-col gap-4 sm:flex-row sm:items-end"
        onSubmit={handleSubmit(async (v) => {
          setFormError(null);
          try {
            await apply(await api.household.create(householdNameSchema.parse(v).name));
          } catch (e) {
            setFormError(applyApiError(e, setError));
          }
        })}
      >
        <div className="flex-1">
          <Field label="Household name" error={errors.name?.message}>
            <Input autoComplete="off" placeholder="e.g. Maple Street" {...register('name')} />
          </Field>
        </div>
        <Button type="submit" loading={isSubmitting}>Create household</Button>
      </form>
      {formError && <Alert tone="error" className="mt-4">{formError}</Alert>}
    </Card>
  );
}

export function ReceivedInvitations({ invitations, inHousehold }: { invitations: ReceivedInvitation[]; inHousehold: boolean }) {
  const apply = useApplyHousehold();
  const locale = useLocale();
  const localDate = useLocalDateOf();
  const [error, setError] = useState<string | null>(null);
  if (invitations.length === 0) return null;
  const act = async (fn: () => Promise<MyHousehold>) => {
    setError(null);
    try {
      await apply(await fn());
    } catch (e) {
      setError(applyApiError(e));
    }
  };
  return (
    <Card>
      <CardHeader>
        <CardTitle>Invitations</CardTitle>
        <CardDescription>
          {inHousehold
            ? 'You can be in one household at a time. Leave your current one to accept another.'
            : 'Joining shares nothing automatically. You choose what to share, item by item.'}
        </CardDescription>
      </CardHeader>
      {error && <Alert tone="error" className="mb-3">{error}</Alert>}
      <ul className="-mx-6 divide-y divide-border">
        {invitations.map((i) => (
          <li key={i.id} className="flex flex-col gap-2 px-6 py-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="font-medium">{i.householdName}</p>
              <p className="text-sm text-text-secondary">
                From {i.invitedByName} · open until {formatDate(localDate(i.expiresAt), locale, { month: 'long', day: 'numeric' })}
              </p>
            </div>
            <div className="flex gap-2">
              <Button size="sm" disabled={inHousehold} onClick={() => act(() => api.household.accept(i.id))}>Join {i.householdName}</Button>
              <Button size="sm" variant="ghost" onClick={() => act(() => api.household.decline(i.id))}>Decline</Button>
            </div>
          </li>
        ))}
      </ul>
    </Card>
  );
}

export function MembersCard({ household }: { household: Household }) {
  const localDate = useLocalDateOf();
  const apply = useApplyHousehold();
  const locale = useLocale();
  const owner = household.myRole === 'OWNER';
  const owners = household.members.filter((m) => m.role === 'OWNER').length;
  const [error, setError] = useState<string | null>(null);
  const [confirm, setConfirm] = useState<string | null>(null);
  const act = async (fn: () => Promise<MyHousehold>) => {
    setError(null);
    try {
      await apply(await fn());
      setConfirm(null);
    } catch (e) {
      setError(applyApiError(e));
    }
  };
  const inviteForm = useForm<InviteInput>({ resolver: zodResolver(inviteSchema), defaultValues: { email: '' } });
  const { register, handleSubmit, reset, setError: setFieldError, formState: { errors, isSubmitting } } = inviteForm;
  const [sent, setSent] = useState<string | null>(null);

  return (
    <Card>
      <CardHeader>
        <CardTitle>Members</CardTitle>
        <CardDescription>Owners can invite and remove people and change shared bills they created.</CardDescription>
      </CardHeader>
      {error && <Alert tone="error" className="mb-3">{error}</Alert>}
      <ul className="-mx-6 divide-y divide-border">
        {household.members.map((m) => (
          <li key={m.userId} className="flex flex-col gap-2 px-6 py-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <p className="flex flex-wrap items-center gap-2 font-medium">
                {m.displayName}{m.me && ' (you)'}
                <Badge className={m.role === 'OWNER' ? undefined : 'border border-border bg-background text-text-secondary'}>
                  {m.role === 'OWNER' ? 'Owner' : 'Member'}
                </Badge>
              </p>
              <p className="text-sm text-text-secondary">{m.email}</p>
            </div>
            {owner && !m.me && (
              <div className="flex flex-wrap gap-1">
                <Button size="sm" variant="ghost" onClick={() => act(() => api.household.setRole(m.userId, m.role === 'OWNER' ? 'MEMBER' : 'OWNER'))}>
                  {m.role === 'OWNER' ? 'Make member' : 'Make owner'}
                </Button>
                {confirm === m.userId ? (
                  <>
                    <Button size="sm" variant="danger" onClick={() => act(() => api.household.removeMember(m.userId))}>Remove {m.displayName}</Button>
                    <Button size="sm" variant="ghost" onClick={() => setConfirm(null)}>Cancel</Button>
                  </>
                ) : (
                  <Button size="sm" variant="ghost" onClick={() => setConfirm(m.userId)}>Remove</Button>
                )}
              </div>
            )}
          </li>
        ))}
      </ul>
      {confirm && confirm !== 'leave' && confirm !== 'dissolve' && (
        <p className="mt-2 text-sm text-text-secondary">Anything they shared becomes private to them again.</p>
      )}

      {owner && (
        <>
          {household.pendingInvitations.length > 0 && (
            <div className="mt-4">
              <h3 className="mb-2 text-sm font-medium">Waiting to join</h3>
              <ul className="flex flex-col gap-2">
                {household.pendingInvitations.map((i) => (
                  <li key={i.id} className="flex items-center justify-between gap-2 text-sm">
                    <span>
                      {i.email}
                      <span className="text-text-secondary"> · until {formatDate(localDate(i.expiresAt), locale, { month: 'short', day: 'numeric' })}</span>
                    </span>
                    <Button size="sm" variant="ghost" onClick={() => act(() => api.household.revokeInvitation(i.id))}>Cancel invite</Button>
                  </li>
                ))}
              </ul>
            </div>
          )}
          <form
            noValidate
            className="mt-4 flex flex-col gap-3 sm:flex-row sm:items-end"
            onSubmit={handleSubmit(async (v) => {
              setError(null);
              setSent(null);
              try {
                await apply(await api.household.invite(v.email.trim()));
                setSent(v.email.trim());
                reset();
              } catch (e) {
                setError(applyApiError(e, setFieldError));
              }
            })}
          >
            <div className="flex-1">
              <Field label="Invite by email" error={errors.email?.message} hint="They’ll need a verified Pocketwise account with this email to join.">
                <Input type="email" autoComplete="off" {...register('email')} />
              </Field>
            </div>
            <Button type="submit" loading={isSubmitting}>Send invite</Button>
          </form>
          {sent && <p role="status" className="mt-2 text-sm text-text-secondary">Invitation sent to {sent}.</p>}
        </>
      )}

      <div className="mt-6 flex flex-wrap items-center gap-2 border-t border-border pt-4">
        {confirm === 'leave' ? (
          <>
            <Button size="sm" variant="danger" onClick={() => act(api.household.leave)}>Yes, leave {household.name}</Button>
            <Button size="sm" variant="ghost" onClick={() => setConfirm(null)}>Stay</Button>
          </>
        ) : (
          <Button size="sm" variant="ghost" onClick={() => setConfirm('leave')}>Leave household</Button>
        )}
        {owner &&
          (confirm === 'dissolve' ? (
            <>
              <Button size="sm" variant="danger" onClick={() => act(api.household.dissolve)}>Yes, close it for everyone</Button>
              <Button size="sm" variant="ghost" onClick={() => setConfirm(null)}>Keep it</Button>
            </>
          ) : (
            <Button size="sm" variant="ghost" onClick={() => setConfirm('dissolve')}>Close household</Button>
          ))}
      </div>
      {confirm === 'leave' && (
        <p className="mt-2 text-sm text-text-secondary">
          What you shared becomes private to you again; shared budgets and goals stay with the household.
          {owner && owners === 1 && household.members.length > 1 && ' The longest-standing member becomes the owner.'}
        </p>
      )}
      {confirm === 'dissolve' && (
        <p className="mt-2 text-sm text-text-secondary">
          Everyone’s shared items become private again and household budgets and goals are archived.
        </p>
      )}
    </Card>
  );
}
