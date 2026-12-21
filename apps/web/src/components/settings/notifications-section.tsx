'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { NotificationPreferences, TypePreference } from '@pocketwise/types';
import { notificationSettingsSchema, type NotificationSettingsInput } from '@pocketwise/validation';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import {
  browserPushState,
  disableBrowserPush,
  enableBrowserPush,
  notificationKeys,
  useNotificationPreferences,
  type BrowserPushState,
} from '@/lib/notifications';

type ChannelKey = 'inApp' | 'email' | 'push' | 'webPush';

const CHANNELS: { key: ChannelKey; label: string }[] = [
  { key: 'inApp', label: 'In Pocketwise' },
  { key: 'email', label: 'Email' },
  { key: 'push', label: 'Phone' },
  { key: 'webPush', label: 'This browser' },
];

const BROWSER_MESSAGES: Record<BrowserPushState, string> = {
  unsupported: 'This browser doesn’t support notifications. Reminders still appear in Pocketwise and by email.',
  unconfigured: 'Browser notifications aren’t set up on this server yet.',
  denied: 'Notifications are blocked for Pocketwise in this browser. You can allow them in your browser’s site settings.',
  off: 'Get reminders on this computer even when Pocketwise isn’t open.',
  on: 'This browser will show Pocketwise reminders.',
};

function hhmm(t: string | null) {
  return t ? t.slice(0, 5) : '';
}

function BrowserNotifications({ configured }: { configured: boolean }) {
  const client = useQueryClient();
  const [state, setState] = useState<BrowserPushState | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    void browserPushState(configured).then(setState);
  }, [configured]);

  if (!state) return null;
  const toggle = async () => {
    setBusy(true);
    setError(null);
    try {
      setState(state === 'on' ? await disableBrowserPush() : await enableBrowserPush());
      await client.invalidateQueries({ queryKey: notificationKeys.preferences });
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  };
  return (
    <div className="flex flex-col gap-3 rounded-md border border-border p-4 sm:flex-row sm:items-center sm:justify-between">
      <div>
        <p className="font-medium">Browser notifications</p>
        <p className="text-sm text-text-secondary" role="status">
          {BROWSER_MESSAGES[state]}
        </p>
        {error && <p className="mt-1 text-sm text-danger-strong">{error}</p>}
      </div>
      {(state === 'on' || state === 'off') && (
        <Button variant={state === 'on' ? 'outline' : 'secondary'} loading={busy} onClick={() => void toggle()}>
          {state === 'on' ? 'Turn off for this browser' : 'Turn on for this browser'}
        </Button>
      )}
    </div>
  );
}

function channelNote(key: ChannelKey, prefs: NotificationPreferences): string | null {
  const c = prefs.channels;
  if (key === 'email' && !c.emailVerified) return 'Confirm your email address to get reminders by email.';
  if (key === 'push' && !c.push) return 'Phone notifications aren’t set up on this server yet.';
  if (key === 'push' && !c.pushDevices) return 'Turn on notifications in the Pocketwise mobile app to use this.';
  if (key === 'webPush' && !c.webPush) return null;
  if (key === 'webPush' && !c.webPushBrowsers) return 'Turn on browser notifications above to use this.';
  return null;
}

function PreferencesForm({ prefs }: { prefs: NotificationPreferences }) {
  const client = useQueryClient();
  const [rows, setRows] = useState<TypePreference[]>(prefs.preferences);
  const [message, setMessage] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const visible = CHANNELS.filter((c) => c.key !== 'webPush' || prefs.channels.webPush);
  const { register, handleSubmit, control, setError, formState: { errors, isSubmitting } } = useForm<NotificationSettingsInput>({
    resolver: zodResolver(notificationSettingsSchema),
    defaultValues: {
      billLeadDays: prefs.billLeadDays,
      quietHoursEnabled: prefs.quietStart !== null,
      quietStart: hhmm(prefs.quietStart) || '22:00',
      quietEnd: hhmm(prefs.quietEnd) || '07:00',
    },
  });
  const quiet = useWatch({ control, name: 'quietHoursEnabled' });

  const set = (type: string, key: ChannelKey, on: boolean) =>
    setRows((rs) => rs.map((r) => (r.type === type ? { ...r, [key]: on } : r)));

  return (
    <form
      noValidate
      className="flex flex-col gap-6"
      onSubmit={handleSubmit(async (values) => {
        setMessage(null);
        const v = notificationSettingsSchema.parse(values);
        try {
          const saved = await api.notifications.updatePreferences({
            billLeadDays: v.billLeadDays,
            quietStart: v.quietHoursEnabled ? v.quietStart : null,
            quietEnd: v.quietHoursEnabled ? v.quietEnd : null,
            preferences: rows.map(({ type, inApp, email, push, webPush }) => ({ type, inApp, email, push, webPush })),
          });
          client.setQueryData(notificationKeys.preferences, saved);
          setMessage({ tone: 'success', text: 'Your notification settings were saved.' });
        } catch (e) {
          setMessage({ tone: 'error', text: applyApiError(e, setError) });
        }
      })}
    >
      {message && <Alert tone={message.tone}>{message.text}</Alert>}

      <div className="overflow-x-auto">
        <table className="w-full min-w-[520px] text-sm">
          <caption className="sr-only">Which reminders you get, and where</caption>
          <thead>
            <tr className="border-b border-border text-left">
              <th scope="col" className="py-2 pr-4 font-medium">Reminder</th>
              {visible.map((c) => (
                <th key={c.key} scope="col" className="px-2 py-2 text-center font-medium">{c.label}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((r) => (
              <tr key={r.type} className="border-b border-border last:border-0">
                <th scope="row" className="py-3 pr-4 text-left font-normal">{r.label}</th>
                {visible.map((c) => {
                  const unavailable = channelNote(c.key, prefs) !== null;
                  return (
                    <td key={c.key} className="px-2 py-3 text-center">
                      <input
                        type="checkbox"
                        className="h-5 w-5 cursor-pointer accent-[var(--color-primary)] disabled:cursor-not-allowed disabled:opacity-50"
                        aria-label={`${r.label}: ${c.label}`}
                        checked={r[c.key]}
                        disabled={unavailable && c.key !== 'inApp'}
                        onChange={(e) => set(r.type, c.key, e.target.checked)}
                      />
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <ul className="flex flex-col gap-1 text-sm text-text-secondary">
        {visible.map((c) => channelNote(c.key, prefs)).filter(Boolean).map((note) => (
          <li key={note}>{note}</li>
        ))}
      </ul>

      <div className="grid gap-4 sm:grid-cols-3">
        <Field label="Remind me about bills" hint="Days before the due date (0 to 14)" error={errors.billLeadDays?.message}>
          <Input type="number" inputMode="numeric" min={0} max={14} {...register('billLeadDays')} />
        </Field>
      </div>

      <fieldset className="flex flex-col gap-3">
        <legend className="sr-only">Quiet hours</legend>
        <Checkbox
          label="Quiet hours"
          hint="Email, phone and browser reminders wait until quiet hours end. They still appear in Pocketwise."
          {...register('quietHoursEnabled')}
        />
        {quiet && (
          <div className="grid gap-4 sm:grid-cols-3">
            <Field label="From" error={errors.quietStart?.message}>
              <Input type="time" {...register('quietStart')} />
            </Field>
            <Field label="Until" error={errors.quietEnd?.message}>
              <Input type="time" {...register('quietEnd')} />
            </Field>
          </div>
        )}
      </fieldset>

      <div>
        <Button type="submit" loading={isSubmitting}>Save notification settings</Button>
      </div>
    </form>
  );
}

export function NotificationsSection() {
  const { data, isLoading, isError } = useNotificationPreferences();
  if (isLoading) return <Spinner label="Loading notification settings" />;
  if (isError || !data) return <Alert tone="error">Notification settings couldn’t be loaded. Please try again.</Alert>;
  return (
    <div className="flex flex-col gap-6">
      <BrowserNotifications configured={data.channels.webPush} />
      <PreferencesForm prefs={data} />
    </div>
  );
}
