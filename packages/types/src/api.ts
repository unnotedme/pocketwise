/** Wire types for the Pocketwise REST API (/api/v1). Mirrors the Java DTOs. */

export type UUID = string;
/** ISO-8601 instant in UTC, e.g. "2026-12-20T17:00:00Z". */
export type Instant = string;
/** Calendar date, e.g. "2026-12-20". */
export type LocalDate = string;

export const BUDGETING_MODES = ['PERSONAL', 'PERSONAL_AND_HOUSEHOLD'] as const;
export type BudgetingMode = (typeof BUDGETING_MODES)[number];

export const CONSENT_TYPES = ['TERMS', 'PRIVACY_POLICY', 'MARKETING_EMAIL', 'BANK_DATA_ACCESS'] as const;
export type ConsentType = (typeof CONSENT_TYPES)[number];

export interface User {
  id: UUID;
  email: string;
  displayName: string;
  emailVerified: boolean;
  defaultCurrency: string;
  timezone: string;
  locale: string;
  budgetingMode: BudgetingMode;
  onboardingCompleted: boolean;
  createdAt: Instant;
  /** False for accounts that sign in only with Google or Apple. */
  hasPassword: boolean;
}

export type SocialProvider = 'google' | 'apple';

export interface AuthProviders {
  google: { enabled: boolean; clientId: string | null };
  apple: { enabled: boolean; clientId: string | null };
}

export interface SocialSignInRequest {
  /** The provider's signed ID token. */
  idToken: string;
  /** The raw nonce generated for this sign-in. */
  nonce: string;
  /** Required when this creates a new account. */
  acceptTerms?: boolean;
  /** Apple shares the name only on the first sign-in. */
  displayName?: string;
  timezone?: string;
  currency?: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: 'Bearer';
  /** Seconds until the access token expires. */
  expiresIn: number;
  /** Present only for mobile clients (X-Client-Type: mobile). */
  refreshToken?: string;
  user: User;
}

export interface RegisterRequest {
  email: string;
  password: string;
  displayName: string;
  acceptTerms: boolean;
  timezone?: string;
  currency?: string;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface UpdateProfileRequest {
  displayName?: string;
  defaultCurrency?: string;
  timezone?: string;
  locale?: string;
  budgetingMode?: BudgetingMode;
}

export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

export interface ConsentState {
  type: ConsentType;
  granted: boolean;
  version: string;
  recordedAt: Instant;
}

export interface CurrencyOption {
  code: string;
  name: string;
}

export const ERROR_CODES = [
  'VALIDATION_ERROR',
  'MALFORMED_REQUEST',
  'INVALID_TOKEN',
  'UNAUTHENTICATED',
  'INVALID_CREDENTIALS',
  'SESSION_EXPIRED',
  'FORBIDDEN',
  'NOT_FOUND',
  'EMAIL_ALREADY_REGISTERED',
  'BUSINESS_RULE_VIOLATION',
  'RATE_LIMITED',
  'INTERNAL_ERROR',
] as const;
export type ErrorCode = (typeof ERROR_CODES)[number];

/** RFC 9457 problem details as returned by the API. */
export interface ApiProblem {
  type: string;
  title: string;
  status: number;
  code: ErrorCode | string;
  detail?: string;
  instance?: string;
  errors?: { field: string; message: string }[];
}

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}
