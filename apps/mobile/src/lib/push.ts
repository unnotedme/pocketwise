import * as Device from 'expo-device';
import * as Notifications from 'expo-notifications';
import { AndroidImportance } from 'expo-notifications';
import { Platform } from 'react-native';
import { api } from './api';

/**
 * Phone notifications go through Firebase Cloud Messaging. On Android the native device token is an FCM token.
 * On iOS it is an APNs token, which FCM can't use without the Firebase iOS SDK; that isn't integrated yet, so
 * iPhone push is reported as unavailable rather than pretending to work.
 */
export type PushResult = 'enabled' | 'denied' | 'simulator' | 'ios-unsupported' | 'error';

export const PUSH_MESSAGES: Record<PushResult, string> = {
  enabled: 'This phone will get Pocketwise reminders.',
  denied: 'Notifications are turned off for Pocketwise. You can turn them on in your phone’s Settings.',
  simulator: 'Phone notifications need a real device.',
  'ios-unsupported': 'Phone notifications on iPhone are coming soon. Reminders still appear in the app and by email.',
  error: 'Phone notifications couldn’t be turned on. Please try again.',
};

let lastToken: string | null = null;

export async function enablePush(): Promise<PushResult> {
  if (Platform.OS === 'ios') return 'ios-unsupported';
  if (!Device.isDevice) return 'simulator';
  try {
    if (Platform.OS === 'android') {
      await Notifications.setNotificationChannelAsync('reminders', {
        name: 'Reminders',
        importance: AndroidImportance.DEFAULT,
      });
    }
    const current = await Notifications.getPermissionsAsync();
    const status = current.granted ? 'granted' : (await Notifications.requestPermissionsAsync()).status;
    if (status !== 'granted') return 'denied';
    const { data } = await Notifications.getDevicePushTokenAsync();
    lastToken = String(data);
    await api.notifications.subscribe({ kind: 'FCM', token: lastToken, platform: 'ANDROID' });
    return 'enabled';
  } catch {
    return 'error';
  }
}

/** On sign-out: this device stops receiving the signed-out user's reminders. */
export async function disablePushForSignOut(): Promise<void> {
  if (!lastToken) return;
  await api.notifications.unsubscribe('FCM', lastToken).catch(() => undefined);
  lastToken = null;
}

/** Only in-app paths are followed when a notification is tapped. */
export function safeLink(link: unknown): string | null {
  return typeof link === 'string' && link.startsWith('/') && !link.startsWith('//') ? link : null;
}

/** Maps web paths to the mobile app's screens (bills and budgets live on the web for now). */
export function mobileRoute(link: string | null): '/' | '/activity' | '/calendar' | '/notifications' {
  switch (link) {
    case '/bills':
    case '/income':
      return '/calendar';
    case '/transactions':
      return '/activity';
    case '/dashboard':
    case '/accounts':
      return '/';
    default:
      return '/notifications';
  }
}
