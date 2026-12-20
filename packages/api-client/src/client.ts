import type {
  Account,
  AuthResponse,
  Bill,
  BillOccurrence,
  BillRequest,
  CalendarRange,
  Category,
  CreateAccountRequest,
  CreateCategoryRequest,
  Dashboard,
  IncomeOccurrence,
  IncomeSource,
  IncomeSourceRequest,
  LocalDate,
  Page,
  PayBillRequest,
  ReceiveIncomeRequest,
  Transaction,
  TransactionFilter,
  TransactionRequest,
  UpdateAccountRequest,
  UpdateCategoryRequest,
  ChangePasswordRequest,
  ConsentState,
  ConsentType,
  CurrencyOption,
  LoginRequest,
  RegisterRequest,
  UpdateProfileRequest,
  User,
} from '@pocketwise/types';
import { ApiError } from './errors';

/**
 * Where tokens live is platform-specific:
 *  - web: access token in memory, refresh token in an HttpOnly cookie (never visible to JS)
 *  - mobile: access token in memory, refresh token in expo-secure-store
 */
export interface TokenStore {
  getAccessToken(): string | null;
  setAccessToken(token: string | null): void;
  /** Mobile only. Web returns null (cookie is sent automatically). */
  getRefreshToken(): Promise<string | null>;
  setRefreshToken(token: string | null): Promise<void>;
}

export interface ApiClientOptions {
  /** e.g. "" for same-origin web, "http://192.168.1.20:8080" for mobile dev. */
  baseUrl: string;
  clientType: 'web' | 'mobile';
  tokens: TokenStore;
  fetch?: typeof fetch;
  /** Called when the session can no longer be refreshed (user must sign in again). */
  onSessionExpired?: () => void;
}

type Method = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

/** Builds a query string from defined values only (never put personal data in URLs). */
export function query(params: object): string {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

interface RequestOptions {
  body?: unknown;
  auth?: boolean;
  /** Internal: prevents infinite refresh loops. */
  retried?: boolean;
}

export function createApiClient(options: ApiClientOptions) {
  const doFetch = options.fetch ?? globalThis.fetch.bind(globalThis);
  let refreshInFlight: Promise<boolean> | null = null;

  const baseHeaders = (): Record<string, string> => ({
    Accept: 'application/json',
    // Web: proves the request came from our JS (CSRF guard for the refresh cookie).
    // Mobile: tells the API to return the refresh token in the body.
    ...(options.clientType === 'mobile' ? { 'X-Client-Type': 'mobile' } : { 'X-Pocketwise-Client': 'web' }),
  });

  async function raw<T>(method: Method, path: string, opts: RequestOptions = {}): Promise<T> {
    const headers = baseHeaders();
    if (opts.body !== undefined) headers['Content-Type'] = 'application/json';
    const access = options.tokens.getAccessToken();
    if (opts.auth !== false && access) headers.Authorization = `Bearer ${access}`;

    let response: Response;
    try {
      response = await doFetch(`${options.baseUrl}/api/v1${path}`, {
        method,
        headers,
        body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
        credentials: options.clientType === 'web' ? 'same-origin' : 'omit',
      });
    } catch (cause) {
      throw ApiError.network(cause);
    }

    if (response.status === 401 && opts.auth !== false && !opts.retried) {
      const refreshed = await refreshSession();
      if (refreshed) return raw<T>(method, path, { ...opts, retried: true });
    }

    if (!response.ok) {
      let problem;
      try {
        problem = await response.json();
      } catch {
        problem = undefined;
      }
      throw new ApiError(response.status, problem);
    }
    if (response.status === 204 || response.status === 202) return undefined as T;
    const text = await response.text();
    return (text ? JSON.parse(text) : undefined) as T;
  }

  async function storeSession(res: AuthResponse): Promise<AuthResponse> {
    options.tokens.setAccessToken(res.accessToken);
    if (options.clientType === 'mobile' && res.refreshToken) {
      await options.tokens.setRefreshToken(res.refreshToken);
    }
    return res;
  }

  async function clearSession(): Promise<void> {
    options.tokens.setAccessToken(null);
    await options.tokens.setRefreshToken(null);
  }

  /** Single-flight refresh: concurrent 401s share one refresh call. */
  function refreshSession(): Promise<boolean> {
    refreshInFlight ??= (async () => {
      try {
        const refreshToken = options.clientType === 'mobile' ? await options.tokens.getRefreshToken() : null;
        if (options.clientType === 'mobile' && !refreshToken) return false;
        const res = await raw<AuthResponse>('POST', '/auth/refresh', {
          auth: false,
          body: refreshToken ? { refreshToken } : {},
        });
        await storeSession(res);
        return true;
      } catch {
        await clearSession();
        options.onSessionExpired?.();
        return false;
      } finally {
        refreshInFlight = null;
      }
    })();
    return refreshInFlight;
  }

  return {
    auth: {
      register: async (body: RegisterRequest) =>
        storeSession(await raw<AuthResponse>('POST', '/auth/register', { body, auth: false })),
      login: async (body: LoginRequest) =>
        storeSession(await raw<AuthResponse>('POST', '/auth/login', { body, auth: false })),
      /** Restores a session on app start. Resolves to the user, or null when signed out. */
      restore: async (): Promise<User | null> => {
        const ok = await refreshSession();
        return ok ? raw<User>('GET', '/users/me') : null;
      },
      logout: async () => {
        const refreshToken = options.clientType === 'mobile' ? await options.tokens.getRefreshToken() : null;
        try {
          await raw<void>('POST', '/auth/logout', { auth: false, body: refreshToken ? { refreshToken } : {} });
        } finally {
          await clearSession();
        }
      },
      verifyEmail: (token: string) => raw<void>('POST', '/auth/verify-email', { body: { token }, auth: false }),
      resendVerification: () => raw<void>('POST', '/auth/resend-verification'),
      forgotPassword: (email: string) => raw<void>('POST', '/auth/forgot-password', { body: { email }, auth: false }),
      resetPassword: (token: string, newPassword: string) =>
        raw<void>('POST', '/auth/reset-password', { body: { token, newPassword }, auth: false }),
    },
    users: {
      me: () => raw<User>('GET', '/users/me'),
      update: (body: UpdateProfileRequest) => raw<User>('PATCH', '/users/me', { body }),
      completeOnboarding: () => raw<User>('POST', '/users/me/onboarding/complete'),
      changePassword: async (body: ChangePasswordRequest) =>
        storeSession(await raw<AuthResponse>('PUT', '/users/me/password', { body })),
      deleteAccount: async (password: string) => {
        await raw<void>('DELETE', '/users/me', { body: { password } });
        await clearSession();
      },
      consents: () => raw<ConsentState[]>('GET', '/users/me/consents'),
      recordConsent: (type: ConsentType, granted: boolean, version: string) =>
        raw<ConsentState[]>('POST', '/users/me/consents', { body: { type, granted, version } }),
    },
    categories: {
      list: () => raw<Category[]>('GET', '/categories'),
      create: (body: CreateCategoryRequest) => raw<Category>('POST', '/categories', { body }),
      update: (id: string, body: UpdateCategoryRequest) => raw<Category>('PATCH', `/categories/${id}`, { body }),
    },
    accounts: {
      list: () => raw<Account[]>('GET', '/accounts'),
      create: (body: CreateAccountRequest) => raw<Account>('POST', '/accounts', { body }),
      update: (id: string, body: UpdateAccountRequest) => raw<Account>('PATCH', `/accounts/${id}`, { body }),
      setBalance: (id: string, currentBalance: string) =>
        raw<Account>('PUT', `/accounts/${id}/balance`, { body: { currentBalance } }),
    },
    transactions: {
      list: (filter: TransactionFilter = {}) => raw<Page<Transaction>>('GET', `/transactions${query(filter)}`),
      get: (id: string) => raw<Transaction>('GET', `/transactions/${id}`),
      create: (body: TransactionRequest) => raw<Transaction>('POST', '/transactions', { body }),
      update: (id: string, body: TransactionRequest) => raw<Transaction>('PUT', `/transactions/${id}`, { body }),
      remove: (id: string) => raw<void>('DELETE', `/transactions/${id}`),
    },
    income: {
      sources: () => raw<IncomeSource[]>('GET', '/income-sources'),
      create: (body: IncomeSourceRequest) => raw<IncomeSource>('POST', '/income-sources', { body }),
      update: (id: string, body: IncomeSourceRequest) => raw<IncomeSource>('PUT', `/income-sources/${id}`, { body }),
      remove: (id: string) => raw<void>('DELETE', `/income-sources/${id}`),
      occurrences: (from: LocalDate, to: LocalDate) =>
        raw<IncomeOccurrence[]>('GET', `/income-occurrences${query({ from, to })}`),
      receive: (id: string, body: ReceiveIncomeRequest = {}) =>
        raw<IncomeOccurrence>('POST', `/income-occurrences/${id}/receive`, { body }),
      miss: (id: string) => raw<IncomeOccurrence>('POST', `/income-occurrences/${id}/miss`),
      reset: (id: string) => raw<IncomeOccurrence>('POST', `/income-occurrences/${id}/reset`),
    },
    bills: {
      list: () => raw<Bill[]>('GET', '/bills'),
      create: (body: BillRequest) => raw<Bill>('POST', '/bills', { body }),
      update: (id: string, body: BillRequest) => raw<Bill>('PUT', `/bills/${id}`, { body }),
      cancel: (id: string) => raw<Bill>('POST', `/bills/${id}/cancel`),
      reactivate: (id: string) => raw<Bill>('POST', `/bills/${id}/reactivate`),
      remove: (id: string) => raw<void>('DELETE', `/bills/${id}`),
      occurrences: (from: LocalDate, to: LocalDate) =>
        raw<BillOccurrence[]>('GET', `/bill-occurrences${query({ from, to })}`),
      changeAmount: (id: string, amount: string) =>
        raw<BillOccurrence>('PATCH', `/bill-occurrences/${id}`, { body: { amount } }),
      pay: (id: string, body: PayBillRequest = {}) =>
        raw<BillOccurrence>('POST', `/bill-occurrences/${id}/payments`, { body }),
      undoPayment: (paymentId: string) => raw<BillOccurrence>('DELETE', `/bill-payments/${paymentId}`),
      skip: (id: string) => raw<BillOccurrence>('POST', `/bill-occurrences/${id}/skip`),
      unskip: (id: string) => raw<BillOccurrence>('POST', `/bill-occurrences/${id}/unskip`),
    },
    dashboard: () => raw<Dashboard>('GET', '/dashboard'),
    calendar: (from: LocalDate, to: LocalDate) => raw<CalendarRange>('GET', `/calendar${query({ from, to })}`),
    meta: {
      currencies: () => raw<CurrencyOption[]>('GET', '/meta/currencies', { auth: false }),
      timezones: () => raw<string[]>('GET', '/meta/timezones', { auth: false }),
    },
  };
}

export type ApiClient = ReturnType<typeof createApiClient>;

/** Simple in-memory store; the web app uses this as-is (refresh token stays in the HttpOnly cookie). */
export function memoryTokenStore(): TokenStore {
  let access: string | null = null;
  let refresh: string | null = null;
  return {
    getAccessToken: () => access,
    setAccessToken: (t) => {
      access = t;
    },
    getRefreshToken: async () => refresh,
    setRefreshToken: async (t) => {
      refresh = t;
    },
  };
}
