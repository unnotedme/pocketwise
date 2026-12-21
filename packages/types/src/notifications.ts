import type { Instant, UUID } from './api';

/** Reminders and notifications (Phase 5). */
export type NotificationType =
  | 'BILL_DUE'
  | 'BILL_PAST_DUE'
  | 'PAYDAY'
  | 'BUDGET_NEARING'
  | 'BUDGET_OVER'
  | 'BANK_ATTENTION'
  | 'HOUSEHOLD_INVITATION';

export const NOTIFICATION_TYPES: NotificationType[] = [
  'BILL_DUE',
  'BILL_PAST_DUE',
  'PAYDAY',
  'BUDGET_NEARING',
  'BUDGET_OVER',
  'BANK_ATTENTION',
  'HOUSEHOLD_INVITATION',
];

export interface AppNotification {
  id: UUID;
  type: NotificationType;
  title: string;
  body: string;
  /** An app path such as "/bills"; never an external URL. */
  link: string | null;
  createdAt: Instant;
  read: boolean;
}

export interface NotificationPage {
  items: AppNotification[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  unreadCount: number;
}

export interface TypePreference {
  type: NotificationType;
  label: string;
  inApp: boolean;
  email: boolean;
  push: boolean;
  webPush: boolean;
}

/** What the server can send and what this user can receive. */
export interface ChannelAvailability {
  email: boolean;
  emailVerified: boolean;
  /** Mobile push is configured on the server (Firebase credentials present). */
  push: boolean;
  pushDevices: boolean;
  /** Browser notifications are configured on the server (VAPID keys present). */
  webPush: boolean;
  webPushBrowsers: boolean;
}

export interface NotificationPreferences {
  billLeadDays: number;
  /** "HH:mm:ss" local times; both null means no quiet hours. */
  quietStart: string | null;
  quietEnd: string | null;
  channels: ChannelAvailability;
  preferences: TypePreference[];
}

export interface NotificationPreferencesRequest {
  billLeadDays: number;
  quietStart: string | null;
  quietEnd: string | null;
  preferences: Omit<TypePreference, 'label'>[];
}

export type PushSubscriptionRequest =
  | { kind: 'FCM'; token: string; platform: 'IOS' | 'ANDROID' }
  | { kind: 'WEB_PUSH'; token: string; p256dh: string; auth: string; platform: 'WEB' };

/** "2 hours ago": calm relative time for the notification list. */
export function relativeTime(iso: string, now: number = Date.now()): string {
  const minutes = Math.max(0, Math.round((now - new Date(iso).getTime()) / 60_000));
  if (minutes < 1) return 'Just now';
  if (minutes < 60) return `${minutes} minute${minutes === 1 ? '' : 's'} ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours} hour${hours === 1 ? '' : 's'} ago`;
  const days = Math.round(hours / 24);
  return `${days} day${days === 1 ? '' : 's'} ago`;
}
