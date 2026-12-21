import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { BankStatusCard } from '@/components/bank/bank-status';

const mockSync = jest.fn();
let mockStatus: unknown;
let mockConnections: unknown[];

jest.mock('@/lib/auth', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA' } }) }));
jest.mock('@/lib/api', () => ({
  api: {
    bank: {
      status: async () => mockStatus,
      connections: async () => mockConnections,
      sync: (...a: unknown[]) => mockSync(...a),
    },
  },
}));

const base = {
  id: 'c1',
  institutionName: 'Development Mock Bank',
  provider: 'MOCK',
  mock: true,
  status: 'ACTIVE',
  lastSyncedAt: new Date(Date.now() - 2 * 60 * 60_000).toISOString(),
  connectedAt: '2026-12-20T12:00:00Z',
  message: null,
  accounts: [],
};

let qc: QueryClient;
afterEach(() => qc.clear());

function renderCard() {
  qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  return render(<QueryClientProvider client={qc}><BankStatusCard /></QueryClientProvider>);
}

describe('BankStatusCard', () => {
  beforeEach(() => {
    mockSync.mockReset();
    mockStatus = { available: true, mock: true, emailVerified: true, connectionCount: 1, maxConnections: 10 };
  });

  it('shows the last sync, labels test data and syncs on request', async () => {
    mockConnections = [base];
    mockSync.mockResolvedValue({ added: 0, updated: 0, removed: 0, matched: 0, connection: base });
    await renderCard();
    expect(await screen.findByText('Synced 2 hours ago')).toBeTruthy();
    expect(screen.getByText('Test data')).toBeTruthy();
    fireEvent.press(screen.getByRole('button', { name: 'Sync now' }));
    await waitFor(() => expect(mockSync).toHaveBeenCalledWith('c1'));
    expect(await screen.findByText('Up to date.')).toBeTruthy();
  });

  it('explains how to fix a connection that needs a sign-in', async () => {
    mockConnections = [{ ...base, status: 'NEEDS_REAUTH', message: 'Development Mock Bank needs you to sign in again.' }];
    await renderCard();
    expect(await screen.findByText('Needs you to sign in')).toBeTruthy();
    expect(screen.getByText(/Reconnect on the Accounts page/)).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Sync now' })).toBeNull();
  });

  it('renders nothing when bank linking is off', async () => {
    mockStatus = { available: false, mock: false, emailVerified: true, connectionCount: 0, maxConnections: 10 };
    mockConnections = [base];
    const { toJSON } = await renderCard();
    await waitFor(() => expect(toJSON()).toBeNull());
  });
});
