import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import HouseholdScreen from '../app/(tabs)/household';

const mockCreate = jest.fn();
let mockMine: unknown;

jest.mock('react-native-safe-area-context', () => ({ SafeAreaView: ({ children }: { children: React.ReactNode }) => children }));
jest.mock('@/lib/auth', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA' } }) }));
jest.mock('@/lib/api', () => ({
  api: {
    household: {
      mine: async () => mockMine,
      create: (...a: unknown[]) => mockCreate(...a),
      summary: async () => {
        throw new Error('not in test');
      },
    },
  },
}));

let qc: QueryClient;
afterEach(() => qc.clear());

function renderScreen() {
  qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  return render(<QueryClientProvider client={qc}><HouseholdScreen /></QueryClientProvider>);
}

describe('Household tab', () => {
  beforeEach(() => mockCreate.mockReset());

  it('asks for a confirmed email before households are available', async () => {
    mockMine = { household: null, invitations: [], emailVerified: false };
    await renderScreen();
    expect(await screen.findByText('Confirm your email first')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Create household' })).toBeNull();
  });

  it('validates and creates a household', async () => {
    mockMine = { household: null, invitations: [], emailVerified: true };
    mockCreate.mockResolvedValue({ household: null, invitations: [], emailVerified: true });
    await renderScreen();
    await fireEvent.press(await screen.findByRole('button', { name: 'Create household' }));
    expect(await screen.findByText('Name your household')).toBeTruthy();
    expect(mockCreate).not.toHaveBeenCalled();
    await fireEvent.changeText(screen.getByLabelText('Household name'), 'Maple Street');
    await fireEvent.press(screen.getByRole('button', { name: 'Create household' }));
    await waitFor(() => expect(mockCreate).toHaveBeenCalledWith('Maple Street'));
  });

  it('shows invitations without exposing anything else', async () => {
    mockMine = {
      household: null,
      invitations: [{ id: 'i1', householdId: 'h1', householdName: 'Maple Street', invitedByName: 'Alex', expiresAt: '2027-01-03T00:00:00Z' }],
      emailVerified: true,
    };
    await renderScreen();
    expect(await screen.findByRole('button', { name: 'Join Maple Street' })).toBeTruthy();
    expect(screen.getByText('Maple Street, from Alex')).toBeTruthy();
  });
});
