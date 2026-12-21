import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import AddScreen from '../app/(tabs)/add';

const mockCreate = jest.fn();
let mockHousehold: { id: string; name: string } | null = null;
const EVERYDAY = '7c9e6679-7425-40de-944b-e07fc1f90ae7';
const GROCERIES = '00000000-0000-4000-8000-000000000102';

jest.mock('react-native-safe-area-context', () => ({ SafeAreaView: ({ children }: { children: React.ReactNode }) => children }));
jest.mock('@/lib/auth', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA' } }) }));
jest.mock('@/lib/api', () => ({
  api: {
    transactions: { create: (...a: unknown[]) => mockCreate(...a) },
    household: { mine: async () => ({ household: mockHousehold, invitations: [], emailVerified: true }) },
    categories: { list: async () => [{ id: '00000000-0000-4000-8000-000000000102', name: 'Groceries', kind: 'EXPENSE', archived: false }] },
    accounts: { list: async () => [{ id: '7c9e6679-7425-40de-944b-e07fc1f90ae7', name: 'Chequing', archived: false, includeInAvailable: true }] },
  },
}));

let qc: QueryClient;
afterEach(() => qc.clear());

function renderScreen() {
  // gcTime: Infinity avoids cache-eviction timers that keep the Jest worker alive after the test.
  qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  return render(<QueryClientProvider client={qc}><AddScreen /></QueryClientProvider>);
}

describe('Quick add (mobile)', () => {
  beforeEach(() => {
    mockCreate.mockReset();
    mockHousehold = null;
  });

  it('validates before calling the API', async () => {
    await renderScreen();
    await fireEvent.press(screen.getByRole('button', { name: 'Add expense' }));
    expect(await screen.findByText('Enter an amount')).toBeTruthy();
    expect(mockCreate).not.toHaveBeenCalled();
  });

  it('records the expense against the everyday account with the chosen category', async () => {
    mockCreate.mockResolvedValue({ id: 't1' });
    await renderScreen();
    await fireEvent.press(await screen.findByRole('radio', { name: 'Groceries' }));
    await screen.findByText(/taken from your everyday account/);
    await fireEvent.changeText(screen.getByLabelText('Amount'), '$42.10');
    await fireEvent.changeText(screen.getByLabelText('What for?'), 'Market');
    await fireEvent.press(screen.getByRole('button', { name: 'Add expense' }));
    await waitFor(() => expect(mockCreate).toHaveBeenCalledWith({ amount: '42.10', description: 'Market', categoryId: GROCERIES, accountId: EVERYDAY, ownership: 'PRIVATE' }));
    expect(await screen.findByText('Added “Market”.')).toBeTruthy();
    expect(screen.queryByLabelText(/Share with/)).toBeNull();
  });

  it('shares with the household only when switched on', async () => {
    mockHousehold = { id: 'h1', name: 'Maple Street' };
    mockCreate.mockResolvedValue({ id: 't2' });
    await renderScreen();
    await fireEvent(await screen.findByLabelText('Share with Maple Street'), 'valueChange', true);
    await fireEvent.changeText(screen.getByLabelText('Amount'), '18');
    await fireEvent.changeText(screen.getByLabelText('What for?'), 'Takeout');
    await fireEvent.press(screen.getByRole('button', { name: 'Add expense' }));
    await waitFor(() => expect(mockCreate).toHaveBeenCalledWith(expect.objectContaining({ amount: '18', ownership: 'SHARED' })));
  });
});
