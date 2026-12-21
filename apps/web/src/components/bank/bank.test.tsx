import { syncedLabel, type BankConnection, type BankStatus } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { BankConnections, ConnectBankButton } from './bank-connections';

const status: BankStatus = {
  available: true,
  provider: 'MOCK',
  providerLabel: 'Development Mock Bank',
  mock: true,
  emailVerified: true,
  connectionCount: 0,
  maxConnections: 10,
};

const connection: BankConnection = {
  id: 'c1',
  institutionName: 'Development Mock Bank',
  provider: 'MOCK',
  mock: true,
  status: 'ACTIVE',
  lastSyncedAt: new Date(Date.now() - 5 * 60_000).toISOString(),
  connectedAt: '2026-12-20T12:00:00Z',
  message: null,
  accounts: [],
};

const bank = {
  status: vi.fn(async () => status),
  connections: vi.fn(async (): Promise<BankConnection[]> => []),
  linkToken: vi.fn(async () => ({ linkToken: 'mock-link-1', expiresAt: '', provider: 'MOCK', mock: true })),
  connect: vi.fn(async () => connection),
  sync: vi.fn(),
  disconnect: vi.fn(async () => undefined),
  reconnected: vi.fn(),
  mock: vi.fn(),
};
vi.mock('@/lib/api', () => ({ api: { bank: new Proxy({}, { get: (_t, k: string) => bank[k as keyof typeof bank] }) } }));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  vi.clearAllMocks();
  bank.status.mockResolvedValue(status);
  bank.connections.mockResolvedValue([]);
});

describe('syncedLabel', () => {
  it('is calm and approximate', () => {
    const now = Date.parse('2026-12-20T12:00:00Z');
    expect(syncedLabel(null, now)).toBe('Not synced yet');
    expect(syncedLabel('2026-12-20T11:59:50Z', now)).toBe('Synced just now');
    expect(syncedLabel('2026-12-20T11:59:00Z', now)).toBe('Synced 1 minute ago');
    expect(syncedLabel('2026-12-20T09:00:00Z', now)).toBe('Synced 3 hours ago');
    expect(syncedLabel('2026-12-18T12:00:00Z', now)).toBe('Synced 2 days ago');
  });
});

describe('ConnectBankButton', () => {
  it('is hidden when bank linking is off', async () => {
    bank.status.mockResolvedValue({ ...status, available: false, provider: null, mock: false });
    wrap(<ConnectBankButton />);
    await waitFor(() => expect(bank.status).toHaveBeenCalled());
    expect(screen.queryByRole('button', { name: /connect a bank/i })).not.toBeInTheDocument();
  });

  it('needs explicit consent, then labels the mock bank as test data', async () => {
    const user = userEvent.setup();
    const onConnected = vi.fn();
    wrap(<ConnectBankButton onConnected={onConnected} />);
    await user.click(await screen.findByRole('button', { name: /connect a bank/i }));

    expect(screen.getByText(/never see your bank password/i)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /continue to your bank/i }));
    expect(await screen.findByText(/agree to share your account data/i)).toBeInTheDocument();
    expect(bank.linkToken).not.toHaveBeenCalled();

    await user.click(screen.getByRole('checkbox', { name: /i agree to share read-only data/i }));
    await user.click(screen.getByRole('button', { name: /continue to your bank/i }));
    expect(await screen.findByText(/test data only/i)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /sign in to the mock bank/i }));
    await waitFor(() => expect(onConnected).toHaveBeenCalledWith(connection));
    expect(bank.connect).toHaveBeenCalledWith({ publicToken: expect.stringMatching(/^mock-public-/), consent: true });
  });

  it('is disabled until the email is confirmed', async () => {
    bank.status.mockResolvedValue({ ...status, emailVerified: false });
    wrap(<ConnectBankButton />);
    expect(await screen.findByRole('button', { name: /connect a bank/i })).toBeDisabled();
  });
});

describe('BankConnections', () => {
  it('shows status, last sync and a calm message when the bank needs a sign-in', async () => {
    bank.connections.mockResolvedValue([
      { ...connection, status: 'NEEDS_REAUTH', message: 'Development Mock Bank needs you to sign in again.' },
    ]);
    wrap(<BankConnections />);
    expect(await screen.findByText('Needs you to sign in')).toBeInTheDocument();
    expect(screen.getByText('Test data')).toBeInTheDocument();
    expect(screen.getByText(/Synced 5 minutes ago/)).toBeInTheDocument();
    expect(screen.getByText(/needs you to sign in again/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reconnect' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /sync now/i })).not.toBeInTheDocument();
  });

  it('disconnects keeping imported data unless asked to remove it', async () => {
    const user = userEvent.setup();
    bank.connections.mockResolvedValue([connection]);
    wrap(<BankConnections />);
    await user.click(await screen.findByRole('button', { name: /disconnect/i }));
    expect(screen.getByRole('radio', { name: /keep it/i })).toBeChecked();
    await user.click(screen.getByRole('radio', { name: /remove it/i }));
    await user.click(screen.getByRole('button', { name: /^disconnect$/i }));
    await waitFor(() => expect(bank.disconnect).toHaveBeenCalledWith('c1', true));
  });
});
