import type { Account } from './budgeting';
import type { Instant, UUID } from './api';

/**
 * Bank connectivity (Phase 4). Provider access tokens never reach clients: only these summaries do.
 */
export type ConnectionStatus = 'ACTIVE' | 'NEEDS_REAUTH' | 'ERROR' | 'REVOKED';

export interface BankStatus {
  /** False when bank linking is turned off on this server (manual tracking still works fully). */
  available: boolean;
  provider: 'MOCK' | 'PLAID' | null;
  providerLabel: string | null;
  /** The development mock bank: fake data, never a real bank. */
  mock: boolean;
  emailVerified: boolean;
  connectionCount: number;
  maxConnections: number;
}

export interface LinkTokenResponse {
  linkToken: string;
  expiresAt: Instant;
  provider: 'MOCK' | 'PLAID';
  mock: boolean;
}

export interface BankConnection {
  id: UUID;
  institutionName: string;
  provider: 'MOCK' | 'PLAID';
  mock: boolean;
  status: ConnectionStatus;
  lastSyncedAt: Instant | null;
  connectedAt: Instant;
  /** Calm, user-facing explanation when the connection needs attention. */
  message: string | null;
  accounts: Account[];
}

export interface BankSyncResult {
  added: number;
  updated: number;
  removed: number;
  matched: number;
  connection: BankConnection;
}

export interface ConnectBankRequest {
  publicToken: string;
  /** Must be true: the user agreed to share read-only account data. */
  consent: boolean;
}

/** "Synced 5 minutes ago": calm and approximate. */
export function syncedLabel(lastSyncedAt: string | null, now: number = Date.now()): string {
  if (!lastSyncedAt) return 'Not synced yet';
  const minutes = Math.max(0, Math.round((now - new Date(lastSyncedAt).getTime()) / 60_000));
  if (minutes < 1) return 'Synced just now';
  if (minutes < 60) return `Synced ${minutes} minute${minutes === 1 ? '' : 's'} ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `Synced ${hours} hour${hours === 1 ? '' : 's'} ago`;
  const days = Math.round(hours / 24);
  return `Synced ${days} day${days === 1 ? '' : 's'} ago`;
}
