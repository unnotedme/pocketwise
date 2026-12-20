'use client';

import { createApiClient, memoryTokenStore } from '@pocketwise/api-client';

/**
 * Browser API client. Requests go to the same origin (/api/v1/*), which Next.js rewrites to the API.
 * The access token lives only in memory; the refresh token is an HttpOnly cookie JS cannot read.
 */
const listeners = new Set<() => void>();

export const api = createApiClient({
  baseUrl: '',
  clientType: 'web',
  tokens: memoryTokenStore(),
  onSessionExpired: () => listeners.forEach((l) => l()),
});

export function onSessionExpired(listener: () => void): () => void {
  listeners.add(listener);
  return () => listeners.delete(listener);
}
