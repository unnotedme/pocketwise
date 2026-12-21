import { describe, expect, it, vi } from 'vitest';
import type { AuthResponse, User } from '@pocketwise/types';
import { createApiClient, memoryTokenStore } from './client';
import { ApiError } from './errors';

const user: User = {
  id: 'u1',
  email: 'sam@example.com',
  displayName: 'Sam',
  emailVerified: false,
  defaultCurrency: 'CAD',
  timezone: 'America/Halifax',
  locale: 'en-CA',
  budgetingMode: 'PERSONAL',
  onboardingCompleted: false,
  createdAt: '2026-12-20T00:00:00Z',
  hasPassword: true,
};

function json(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

function auth(access: string, refresh?: string): AuthResponse {
  return { accessToken: access, tokenType: 'Bearer', expiresIn: 900, refreshToken: refresh, user };
}

describe('api client', () => {
  it('web: sends CSRF header, same-origin credentials, and keeps access token in memory', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(json(200, auth('A1'))).mockResolvedValueOnce(json(200, user));
    const tokens = memoryTokenStore();
    const api = createApiClient({ baseUrl: '', clientType: 'web', tokens, fetch: fetchMock });

    await api.auth.login({ email: 'sam@example.com', password: 'x' });
    expect(tokens.getAccessToken()).toBe('A1');
    expect(await tokens.getRefreshToken()).toBeNull();

    await api.users.me();
    const [url, init] = fetchMock.mock.calls[1]!;
    expect(url).toBe('/api/v1/users/me');
    expect(init.headers.Authorization).toBe('Bearer A1');
    expect(init.headers['X-Pocketwise-Client']).toBe('web');
    expect(init.credentials).toBe('same-origin');
  });

  it('mobile: stores refresh token and sends client type header', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(json(201, auth('A1', 'R1')));
    const tokens = memoryTokenStore();
    const api = createApiClient({ baseUrl: 'http://api', clientType: 'mobile', tokens, fetch: fetchMock });
    await api.auth.register({ email: 'a@b.co', password: 'x'.repeat(10), displayName: 'A', acceptTerms: true });
    expect(await tokens.getRefreshToken()).toBe('R1');
    expect(fetchMock.mock.calls[0]![1].headers['X-Client-Type']).toBe('mobile');
  });

  it('social sign-in posts the ID token without auth and stores the session', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(json(200, auth('A1', 'R1')));
    const tokens = memoryTokenStore();
    const api = createApiClient({ baseUrl: 'http://api', clientType: 'mobile', tokens, fetch: fetchMock });
    await api.auth.social('apple', { idToken: 'T', nonce: 'N', acceptTerms: true });
    const [url, init] = fetchMock.mock.calls[0]!;
    expect(url).toBe('http://api/api/v1/auth/social/apple');
    expect(JSON.parse(init.body)).toEqual({ idToken: 'T', nonce: 'N', acceptTerms: true });
    expect(init.headers.Authorization).toBeUndefined();
    expect(await tokens.getRefreshToken()).toBe('R1');
  });

  it('deletes a password-less account with the DELETE confirmation', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(json(201, auth('A1', 'R1'))).mockResolvedValueOnce(new Response(null, { status: 204 }));
    const api = createApiClient({ baseUrl: 'http://api', clientType: 'mobile', tokens: memoryTokenStore(), fetch: fetchMock });
    await api.auth.register({ email: 'a@b.co', password: 'x'.repeat(10), displayName: 'A', acceptTerms: true });
    await api.users.deleteAccount(null);
    expect(JSON.parse(fetchMock.mock.calls[1]![1].body)).toEqual({ confirmation: 'DELETE' });
  });

  it('refreshes once on 401 and retries the original request', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, { code: 'UNAUTHENTICATED', status: 401 }))
      .mockResolvedValueOnce(json(200, auth('A2', 'R2')))
      .mockResolvedValueOnce(json(200, user));
    const tokens = memoryTokenStore();
    tokens.setAccessToken('expired');
    await tokens.setRefreshToken('R1');
    const api = createApiClient({ baseUrl: '', clientType: 'mobile', tokens, fetch: fetchMock });

    await expect(api.users.me()).resolves.toEqual(user);
    expect(JSON.parse(fetchMock.mock.calls[1]![1].body)).toEqual({ refreshToken: 'R1' });
    expect(fetchMock.mock.calls[2]![1].headers.Authorization).toBe('Bearer A2');
    expect(await tokens.getRefreshToken()).toBe('R2');
  });

  it('shares a single refresh between concurrent 401s', async () => {
    let refreshCalls = 0;
    const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
      if (url.endsWith('/auth/refresh')) {
        refreshCalls++;
        return json(200, auth('A2', 'R2'));
      }
      const authz = (init.headers as Record<string, string>).Authorization;
      return authz === 'Bearer A2' ? json(200, user) : json(401, { code: 'UNAUTHENTICATED' });
    });
    const tokens = memoryTokenStore();
    tokens.setAccessToken('old');
    await tokens.setRefreshToken('R1');
    const api = createApiClient({ baseUrl: '', clientType: 'mobile', tokens, fetch: fetchMock as typeof fetch });
    await Promise.all([api.users.me(), api.users.me(), api.users.me()]);
    expect(refreshCalls).toBe(1);
  });

  it('clears tokens and notifies when refresh fails', async () => {
    const onSessionExpired = vi.fn();
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(json(401, { code: 'UNAUTHENTICATED' }))
      .mockResolvedValueOnce(json(401, { code: 'SESSION_EXPIRED' }));
    const tokens = memoryTokenStore();
    tokens.setAccessToken('old');
    await tokens.setRefreshToken('R1');
    const api = createApiClient({ baseUrl: '', clientType: 'mobile', tokens, fetch: fetchMock, onSessionExpired });
    await expect(api.users.me()).rejects.toBeInstanceOf(ApiError);
    expect(onSessionExpired).toHaveBeenCalledOnce();
    expect(tokens.getAccessToken()).toBeNull();
    expect(await tokens.getRefreshToken()).toBeNull();
  });

  it('maps problem details to ApiError with field errors', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(
      json(400, {
        status: 400,
        code: 'VALIDATION_ERROR',
        detail: 'Please check the highlighted fields.',
        errors: [{ field: 'email', message: 'must be a well-formed email address' }],
      }),
    );
    const api = createApiClient({ baseUrl: '', clientType: 'web', tokens: memoryTokenStore(), fetch: fetchMock });
    const err = await api.auth.forgotPassword('bad').catch((e: unknown) => e);
    expect(err).toBeInstanceOf(ApiError);
    expect((err as ApiError).code).toBe('VALIDATION_ERROR');
    expect((err as ApiError).fieldErrors.email).toMatch(/email/);
  });

  it('wraps network failures', async () => {
    const fetchMock = vi.fn().mockRejectedValueOnce(new TypeError('Failed to fetch'));
    const api = createApiClient({ baseUrl: '', clientType: 'web', tokens: memoryTokenStore(), fetch: fetchMock });
    await expect(api.meta.currencies()).rejects.toMatchObject({ code: 'NETWORK_ERROR', status: 0 });
  });
});

describe('bank client', () => {
  it('calls the bank endpoints and only adds deleteImported when asked', async () => {
    const fetchMock = vi.fn().mockImplementation(async () => json(200, {}));
    const api = createApiClient({ baseUrl: '', clientType: 'web', tokens: memoryTokenStore(), fetch: fetchMock });
    await api.bank.linkToken();
    await api.bank.linkToken('c1');
    await api.bank.connect({ publicToken: 'mock-public-1', consent: true });
    await api.bank.disconnect('c1');
    await api.bank.disconnect('c1', true);
    await api.bank.mock('c1', 'new-activity');
    const calls = fetchMock.mock.calls.map(([url, init]) => [init.method, url, init.body ?? null]);
    expect(calls).toEqual([
      ['POST', '/api/v1/bank/link-token', '{}'],
      ['POST', '/api/v1/bank/link-token', '{"connectionId":"c1"}'],
      ['POST', '/api/v1/bank/connections', '{"publicToken":"mock-public-1","consent":true}'],
      ['DELETE', '/api/v1/bank/connections/c1', null],
      ['DELETE', '/api/v1/bank/connections/c1?deleteImported=true', null],
      ['POST', '/api/v1/bank/connections/c1/mock/new-activity', null],
    ]);
  });
});

describe('notifications client', () => {
  it('calls the notification endpoints', async () => {
    const fetchMock = vi.fn().mockImplementation(async () => json(200, {}));
    const api = createApiClient({ baseUrl: '', clientType: 'web', tokens: memoryTokenStore(), fetch: fetchMock });
    await api.notifications.list();
    await api.notifications.list({ unreadOnly: true, page: 1 });
    await api.notifications.markRead('n1');
    await api.notifications.markAllRead();
    await api.notifications.subscribe({ kind: 'FCM', token: 't1', platform: 'IOS' });
    await api.notifications.unsubscribe('FCM', 't1');
    await api.reports({ month: '2026-11', months: 12 });
    const calls = fetchMock.mock.calls.map(([url, init]) => [init.method, url, init.body ?? null]);
    expect(calls).toEqual([
      ['GET', '/api/v1/notifications', null],
      ['GET', '/api/v1/notifications?unreadOnly=true&page=1', null],
      ['POST', '/api/v1/notifications/n1/read', null],
      ['POST', '/api/v1/notifications/read-all', null],
      ['POST', '/api/v1/push-subscriptions', '{"kind":"FCM","token":"t1","platform":"IOS"}'],
      ['DELETE', '/api/v1/push-subscriptions', '{"kind":"FCM","token":"t1"}'],
      ['GET', '/api/v1/reports?month=2026-11&months=12', null],
    ]);
  });
});

describe('query()', () => {
  it('drops empty values and encodes the rest', async () => {
    const { query } = await import('./client');
    expect(query({ from: '2026-12-01', q: 'tim hortons & co', page: 0, accountId: undefined, x: '' })).toBe(
      '?from=2026-12-01&q=tim+hortons+%26+co&page=0',
    );
    expect(query({})).toBe('');
  });
});
