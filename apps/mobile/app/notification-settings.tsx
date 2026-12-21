import type { NotificationPreferences, TypePreference } from '@pocketwise/types';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { ActivityIndicator, Switch, Text, View } from 'react-native';
import { OptionChips } from '@/components/option-chips';
import { Button, Card, FormError, Screen } from '@/components/ui';
import { api } from '@/lib/api';
import { errorMessage } from '@/lib/errors';
import { notificationKeys, useNotificationPreferences } from '@/lib/notifications';
import { enablePush, PUSH_MESSAGES, type PushResult } from '@/lib/push';
import { text, theme } from '@/theme';

type ChannelKey = 'inApp' | 'email' | 'push';
const CHANNELS: { key: ChannelKey; label: string }[] = [
  { key: 'inApp', label: 'In the app' },
  { key: 'email', label: 'Email' },
  { key: 'push', label: 'Phone' },
];
const LEAD_DAYS = ['0', '1', '2', '3', '5', '7'] as const;

function Toggle({ label, value, disabled, onChange }: { label: string; value: boolean; disabled?: boolean; onChange: (v: boolean) => void }) {
  return (
    <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', minHeight: 44 }}>
      <Text style={[text.body, disabled && { color: theme.colors.textSecondary }]}>{label}</Text>
      <Switch
        accessibilityLabel={label}
        value={value}
        disabled={disabled}
        onValueChange={onChange}
        trackColor={{ true: theme.colors.primary, false: theme.colors.border }}
      />
    </View>
  );
}

export function NotificationSettingsForm({ prefs }: { prefs: NotificationPreferences }) {
  const qc = useQueryClient();
  const [rows, setRows] = useState<TypePreference[]>(prefs.preferences);
  const [lead, setLead] = useState(String(prefs.billLeadDays));
  const [quiet, setQuiet] = useState(prefs.quietStart !== null);
  const [saving, setSaving] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [push, setPush] = useState<PushResult | null>(null);

  const unavailable = (key: ChannelKey) =>
    (key === 'email' && !prefs.channels.emailVerified) || (key === 'push' && (!prefs.channels.push || !prefs.channels.pushDevices));

  return (
    <>
      <Card style={{ gap: 8 }}>
        <Text style={text.heading} accessibilityRole="header">Phone notifications</Text>
        <Text style={text.muted} accessibilityLiveRegion="polite">
          {push ? PUSH_MESSAGES[push] : prefs.channels.pushDevices ? PUSH_MESSAGES.enabled : 'Get reminders even when Pocketwise is closed.'}
        </Text>
        {!prefs.channels.pushDevices && push !== 'enabled' && (
          <Button
            label="Turn on phone notifications"
            variant="secondary"
            onPress={async () => {
              const result = await enablePush();
              setPush(result);
              if (result === 'enabled') await qc.invalidateQueries({ queryKey: notificationKeys.preferences });
            }}
          />
        )}
      </Card>
      <Card style={{ gap: 16 }}>
        <Text style={text.heading} accessibilityRole="header">Which reminders, and where</Text>
        {!prefs.channels.emailVerified && <Text style={text.muted}>Confirm your email address to get reminders by email.</Text>}
        {rows.map((r) => (
          <View key={r.type} style={{ gap: 4 }} accessibilityRole="summary">
            <Text style={[text.body, { fontWeight: '600' }]}>{r.label}</Text>
            {CHANNELS.map((c) => (
              <Toggle
                key={c.key}
                label={`${c.label}`}
                value={r[c.key]}
                disabled={c.key !== 'inApp' && unavailable(c.key)}
                onChange={(v) => setRows((rs) => rs.map((x) => (x.type === r.type ? { ...x, [c.key]: v } : x)))}
              />
            ))}
          </View>
        ))}
      </Card>
      <Card style={{ gap: 16 }}>
        <OptionChips
          label="Remind me about bills (days before)"
          options={LEAD_DAYS.map((d) => ({ value: d, label: d === '0' ? 'Same day' : d }))}
          value={(LEAD_DAYS as readonly string[]).includes(lead) ? lead : '3'}
          onChange={setLead}
        />
        <Toggle label="Quiet hours (10 pm to 7 am)" value={quiet} onChange={setQuiet} />
        <Text style={text.muted}>During quiet hours, email and phone reminders wait. They still appear in the app.</Text>
      </Card>
      <FormError message={error} />
      {message && <Text style={text.muted} accessibilityLiveRegion="polite">{message}</Text>}
      <Button
        label="Save reminder settings"
        loading={saving}
        onPress={async () => {
          setSaving(true);
          setError(null);
          setMessage(null);
          try {
            const saved = await api.notifications.updatePreferences({
              billLeadDays: Number(lead),
              quietStart: quiet ? (prefs.quietStart ?? '22:00') : null,
              quietEnd: quiet ? (prefs.quietEnd ?? '07:00') : null,
              preferences: rows.map(({ type, inApp, email, push: p, webPush }) => ({ type, inApp, email, push: p, webPush })),
            });
            qc.setQueryData(notificationKeys.preferences, saved);
            setMessage('Saved.');
          } catch (e) {
            setError(errorMessage(e));
          } finally {
            setSaving(false);
          }
        }}
      />
    </>
  );
}

export default function NotificationSettingsScreen() {
  const { data, isLoading, error } = useNotificationPreferences();
  return (
    <Screen underHeader>
      {isLoading && <ActivityIndicator accessibilityLabel="Loading reminder settings" />}
      {error && <FormError message="Reminder settings couldn’t be loaded. Please try again." />}
      {data && <NotificationSettingsForm prefs={data} />}
    </Screen>
  );
}
