'use client';

import { isApiError } from '@pocketwise/api-client';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './api';

export const notificationKeys = {
  all: ['notifications'] as const,
  unread: ['notifications', 'unread'] as const,
  list: (unreadOnly: boolean, page: number) => ['notifications', 'list', unreadOnly, page] as const,
  preferences: ['notifications', 'preferences'] as const,
};

/** Polled once a minute while the tab is visible; cheap (a single count). */
export const useUnreadCount = () =>
  useQuery({
    queryKey: notificationKeys.unread,
    queryFn: async () => (await api.notifications.unreadCount()).unreadCount,
    refetchInterval: 60_000,
    refetchIntervalInBackground: false,
  });

export const useNotifications = (unreadOnly: boolean, page: number) =>
  useQuery({ queryKey: notificationKeys.list(unreadOnly, page), queryFn: () => api.notifications.list({ unreadOnly, page }) });

export const useNotificationPreferences = () =>
  useQuery({ queryKey: notificationKeys.preferences, queryFn: api.notifications.preferences });

export function useMarkRead() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (id: string | 'all') => (id === 'all' ? api.notifications.markAllRead() : api.notifications.markRead(id)),
    onSettled: () => client.invalidateQueries({ queryKey: notificationKeys.all }),
  });
}

// ---- Browser (Web Push) notifications ------------------------------------------------------

export type BrowserPushState = 'unsupported' | 'unconfigured' | 'denied' | 'off' | 'on';

export function browserSupportsPush(): boolean {
  return typeof window !== 'undefined' && 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;
}

/** Decodes a base64url VAPID key into the bytes PushManager.subscribe expects. */
export function urlBase64ToUint8Array(base64: string): Uint8Array<ArrayBuffer> {
  const padded = (base64 + '='.repeat((4 - (base64.length % 4)) % 4)).replace(/-/g, '+').replace(/_/g, '/');
  const raw = atob(padded);
  const out = new Uint8Array(new ArrayBuffer(raw.length));
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out;
}

function toBase64Url(buffer: ArrayBuffer | null): string {
  if (!buffer) return '';
  let s = '';
  new Uint8Array(buffer).forEach((b) => (s += String.fromCharCode(b)));
  return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export async function browserPushState(serverConfigured: boolean): Promise<BrowserPushState> {
  if (!browserSupportsPush()) return 'unsupported';
  if (!serverConfigured) return 'unconfigured';
  if (Notification.permission === 'denied') return 'denied';
  const reg = await navigator.serviceWorker.getRegistration('/');
  const sub = await reg?.pushManager.getSubscription();
  return sub ? 'on' : 'off';
}

/** Asks for permission (from a click only), subscribes this browser and registers it with the API. */
export async function enableBrowserPush(): Promise<BrowserPushState> {
  if (!browserSupportsPush()) return 'unsupported';
  let key: string;
  try {
    key = (await api.notifications.webPushKey()).publicKey;
  } catch (e) {
    if (isApiError(e) && e.status === 404) return 'unconfigured';
    throw e;
  }
  const permission = await Notification.requestPermission();
  if (permission !== 'granted') return permission === 'denied' ? 'denied' : 'off';
  const reg = await navigator.serviceWorker.register('/sw.js', { scope: '/' });
  await navigator.serviceWorker.ready;
  const sub =
    (await reg.pushManager.getSubscription()) ??
    (await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: urlBase64ToUint8Array(key) }));
  await api.notifications.subscribe({
    kind: 'WEB_PUSH',
    token: sub.endpoint,
    p256dh: toBase64Url(sub.getKey('p256dh')),
    auth: toBase64Url(sub.getKey('auth')),
    platform: 'WEB',
  });
  return 'on';
}

export async function disableBrowserPush(): Promise<BrowserPushState> {
  const reg = await navigator.serviceWorker.getRegistration('/');
  const sub = await reg?.pushManager.getSubscription();
  if (sub) {
    await api.notifications.unsubscribe('WEB_PUSH', sub.endpoint).catch(() => undefined);
    await sub.unsubscribe();
  }
  return 'off';
}
