import type {
  AffordRequest,
  AffordResult,
  CategoryRule,
  CategoryRuleRequest,
  CsvLayout,
  Forecast,
  ImportPreview,
  ImportRequest,
  RecurringSuggestion,
  SettleUp,
  Settlement,
  SettlementRequest,
  StatementImport,
  SocialProvider,
  SocialSignInRequest,
  Account,
  AuthProviders,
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
  Budget,
  BudgetRequest,
  ContributionRequest,
  ContributionResult,
  ContributionToGoalRequest,
  GoalRequest,
  HouseholdRole,
  HouseholdSummary,
  MyHousehold,
  RecordScope,
  SavingsGoal,
  BankConnection,
  BankStatus,
  BankSyncResult,
  NotificationPage,
  Report,
  NotificationPreferences,
  NotificationPreferencesRequest,
  PushSubscriptionRequest,
  ConnectBankRequest,
  LinkTokenResponse,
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
  /** Return the body as text instead of parsing JSON (exports keep their exact formatting). */
  asText?: boolean;
  body?: unknown;
  /** Multipart upload; the browser sets the boundary header. */
  form?: FormData;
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
    if (opts.body !== undefined && !opts.form) headers['Content-Type'] = 'application/json';
    const access = options.tokens.getAccessToken();
    if (opts.auth !== false && access) headers.Authorization = `Bearer ${access}`;

    let response: Response;
    try {
      response = await doFetch(`${options.baseUrl}/api/v1${path}`, {
        method,
        headers,
        body: opts.form ?? (opts.body === undefined ? undefined : JSON.stringify(opts.body)),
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
    if (opts.asText) return text as T;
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
      /** Which of Google / Apple sign-in are configured on this server. */
      providers: () => raw<AuthProviders>('GET', '/auth/providers', { auth: false }),
      /** Sign in (or create an account) with a provider's ID token. */
      social: async (provider: SocialProvider, body: SocialSignInRequest) =>
        storeSession(await raw<AuthResponse>('POST', `/auth/social/${provider}`, { body, auth: false })),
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
      /** Pass the password, or null for accounts that sign in only with Google or Apple (sends DELETE instead). */
      deleteAccount: async (password: string | null) => {
        await raw<void>('DELETE', '/users/me', { body: password === null ? { confirmation: 'DELETE' } : { password } });
        await clearSession();
      },
      /** Everything Pocketwise holds about you, as a JSON document (text, unparsed). */
      exportData: () => raw<string>('GET', '/users/me/export', { asText: true }),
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
      list: (scope: RecordScope = 'MINE') => raw<Bill[]>('GET', `/bills${query({ scope })}`),
      create: (body: BillRequest) => raw<Bill>('POST', '/bills', { body }),
      update: (id: string, body: BillRequest) => raw<Bill>('PUT', `/bills/${id}`, { body }),
      cancel: (id: string) => raw<Bill>('POST', `/bills/${id}/cancel`),
      reactivate: (id: string) => raw<Bill>('POST', `/bills/${id}/reactivate`),
      remove: (id: string) => raw<void>('DELETE', `/bills/${id}`),
      occurrences: (from: LocalDate, to: LocalDate, scope: RecordScope = 'MINE') =>
        raw<BillOccurrence[]>('GET', `/bill-occurrences${query({ from, to, scope })}`),
      changeAmount: (id: string, amount: string) =>
        raw<BillOccurrence>('PATCH', `/bill-occurrences/${id}`, { body: { amount } }),
      pay: (id: string, body: PayBillRequest = {}) =>
        raw<BillOccurrence>('POST', `/bill-occurrences/${id}/payments`, { body }),
      undoPayment: (paymentId: string) => raw<BillOccurrence>('DELETE', `/bill-payments/${paymentId}`),
      skip: (id: string) => raw<BillOccurrence>('POST', `/bill-occurrences/${id}/skip`),
      unskip: (id: string) => raw<BillOccurrence>('POST', `/bill-occurrences/${id}/unskip`),
    },
    categoryRules: {
      list: () => raw<CategoryRule[]>('GET', '/category-rules'),
      create: (body: CategoryRuleRequest) => raw<CategoryRule>('POST', '/category-rules', { body }),
      update: (id: string, body: CategoryRuleRequest) => raw<CategoryRule>('PUT', `/category-rules/${id}`, { body }),
      remove: (id: string) => raw<void>('DELETE', `/category-rules/${id}`),
    },
    imports: {
      /** Reads a bank CSV/OFX/QFX file and shows what would be imported; saves nothing. */
      preview: (accountId: string, file: Blob, fileName: string, layout?: Partial<CsvLayout> | null) => {
        const form = new FormData();
        form.append('file', file, fileName);
        if (layout) form.append('layout', new Blob([JSON.stringify(layout)], { type: 'application/json' }));
        return raw<ImportPreview>('POST', `/imports/preview${query({ accountId })}`, { form });
      },
      create: (body: ImportRequest) => raw<StatementImport>('POST', '/imports', { body }),
      list: () => raw<StatementImport[]>('GET', '/imports'),
      undo: (id: string) => raw<StatementImport>('DELETE', `/imports/${id}`),
    },
    recurring: {
      suggestions: () => raw<RecurringSuggestion[]>('GET', '/recurring-suggestions'),
      dismiss: (merchantKey: string) =>
        raw<void>('POST', '/recurring-suggestions/dismissals', { body: { merchantKey } }),
      restore: (merchantKey: string) =>
        raw<void>('DELETE', '/recurring-suggestions/dismissals', { body: { merchantKey } }),
    },
    forecast: {
      get: (days = 60, everyday = true) => raw<Forecast>('GET', `/forecast${query({ days, everyday })}`),
      afford: (body: AffordRequest) => raw<AffordResult>('POST', '/forecast/afford', { body }),
    },
    household: {
      mine: () => raw<MyHousehold>('GET', '/household'),
      create: (name: string) => raw<MyHousehold>('POST', '/household', { body: { name } }),
      rename: (name: string) => raw<MyHousehold>('PATCH', '/household', { body: { name } }),
      dissolve: () => raw<MyHousehold>('DELETE', '/household'),
      leave: () => raw<MyHousehold>('POST', '/household/leave'),
      invite: (email: string) => raw<MyHousehold>('POST', '/household/invitations', { body: { email } }),
      revokeInvitation: (id: string) => raw<MyHousehold>('DELETE', `/household/invitations/${id}`),
      accept: (id: string) => raw<MyHousehold>('POST', `/household-invitations/${id}/accept`),
      decline: (id: string) => raw<MyHousehold>('POST', `/household-invitations/${id}/decline`),
      removeMember: (userId: string) => raw<MyHousehold>('DELETE', `/household/members/${userId}`),
      setRole: (userId: string, role: HouseholdRole) =>
        raw<MyHousehold>('PUT', `/household/members/${userId}/role`, { body: { role } }),
      summary: () => raw<HouseholdSummary>('GET', '/household/summary'),
      settleUp: () => raw<SettleUp>('GET', '/household/settle-up'),
      recordSettlement: (body: SettlementRequest) => raw<Settlement>('POST', '/household/settlements', { body }),
      removeSettlement: (id: string) => raw<void>('DELETE', `/household/settlements/${id}`),
      contributions: (body: ContributionRequest) =>
        raw<ContributionResult>('POST', '/household/contributions', { body }),
    },
    budgets: {
      /** month: YYYY-MM, default this month. */
      list: (month?: string) => raw<Budget[]>('GET', `/budgets${query({ month })}`),
      create: (body: BudgetRequest) => raw<Budget>('POST', '/budgets', { body }),
      update: (id: string, body: BudgetRequest) => raw<Budget>('PUT', `/budgets/${id}`, { body }),
      remove: (id: string) => raw<void>('DELETE', `/budgets/${id}`),
    },
    goals: {
      list: () => raw<SavingsGoal[]>('GET', '/savings-goals'),
      create: (body: GoalRequest) => raw<SavingsGoal>('POST', '/savings-goals', { body }),
      update: (id: string, body: GoalRequest) => raw<SavingsGoal>('PUT', `/savings-goals/${id}`, { body }),
      remove: (id: string) => raw<void>('DELETE', `/savings-goals/${id}`),
      contribute: (id: string, body: ContributionToGoalRequest) =>
        raw<SavingsGoal>('POST', `/savings-goals/${id}/contributions`, { body }),
      removeContribution: (id: string) => raw<SavingsGoal>('DELETE', `/savings-contributions/${id}`),
    },
    bank: {
      status: () => raw<BankStatus>('GET', '/bank/status'),
      /** connectionId: repair an existing connection (the provider's update mode). */
      linkToken: (connectionId?: string) =>
        raw<LinkTokenResponse>('POST', '/bank/link-token', { body: connectionId ? { connectionId } : {} }),
      connect: (body: ConnectBankRequest) => raw<BankConnection>('POST', '/bank/connections', { body }),
      connections: () => raw<BankConnection[]>('GET', '/bank/connections'),
      sync: (id: string) => raw<BankSyncResult>('POST', `/bank/connections/${id}/sync`),
      /** Call after the user finished the provider's sign-in again. */
      reconnected: (id: string) => raw<BankConnection>('POST', `/bank/connections/${id}/reconnect`),
      disconnect: (id: string, deleteImported = false) =>
        raw<void>('DELETE', `/bank/connections/${id}${query({ deleteImported: deleteImported || undefined })}`),
      /** Development mock bank only (404 with a real provider). */
      mock: (id: string, action: 'new-activity' | 'require-login') =>
        raw<BankSyncResult>('POST', `/bank/connections/${id}/mock/${action}`),
    },
    notifications: {
      list: (params: { unreadOnly?: boolean; page?: number; size?: number } = {}) =>
        raw<NotificationPage>('GET', `/notifications${query({ ...params, unreadOnly: params.unreadOnly || undefined })}`),
      unreadCount: () => raw<{ unreadCount: number }>('GET', '/notifications/unread-count'),
      markRead: (id: string) => raw<void>('POST', `/notifications/${id}/read`),
      markAllRead: () => raw<void>('POST', '/notifications/read-all'),
      preferences: () => raw<NotificationPreferences>('GET', '/notification-preferences'),
      updatePreferences: (body: NotificationPreferencesRequest) =>
        raw<NotificationPreferences>('PUT', '/notification-preferences', { body }),
      /** 404 (ApiError NOT_FOUND) when browser notifications aren't configured on the server. */
      webPushKey: () => raw<{ publicKey: string }>('GET', '/notifications/web-push-key'),
      subscribe: (body: PushSubscriptionRequest) => raw<void>('POST', '/push-subscriptions', { body }),
      unsubscribe: (kind: 'FCM' | 'WEB_PUSH', token: string) =>
        raw<void>('DELETE', '/push-subscriptions', { body: { kind, token } }),
    },
    /** month "YYYY-MM" (default: this month), months 1–24 (default 6). */
    reports: (params: { month?: string; months?: number } = {}) => raw<Report>('GET', `/reports${query(params)}`),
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
