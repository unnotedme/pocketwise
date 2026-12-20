import { createApiClient, type TokenStore } from '@pocketwise/api-client';
import * as SecureStore from 'expo-secure-store';

const REFRESH_KEY = 'pocketwise.refreshToken';

/** Access token in memory only; refresh token in the device keychain/keystore. */
let accessToken: string | null = null;
const tokenStore: TokenStore = {
  getAccessToken: () => accessToken,
  setAccessToken: (t) => {
    accessToken = t;
  },
  getRefreshToken: () => SecureStore.getItemAsync(REFRESH_KEY),
  setRefreshToken: async (t) => {
    if (t) await SecureStore.setItemAsync(REFRESH_KEY, t, { keychainAccessible: SecureStore.AFTER_FIRST_UNLOCK_THIS_DEVICE_ONLY });
    else await SecureStore.deleteItemAsync(REFRESH_KEY);
  },
};

const listeners = new Set<() => void>();

export const api = createApiClient({
  baseUrl: process.env.EXPO_PUBLIC_API_URL ?? 'http://localhost:8080',
  clientType: 'mobile',
  tokens: tokenStore,
  onSessionExpired: () => listeners.forEach((l) => l()),
});

export function onSessionExpired(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}
