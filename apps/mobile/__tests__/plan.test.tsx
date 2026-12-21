import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import type { ReactNode } from 'react';
import PlanScreen from '../app/(tabs)/plan';
import ReportsScreen from '../app/reports';
import AccountsScreen from '../app/accounts';

const mockPush = jest.fn();
const mockContribute = jest.fn();
const mockCreateAccount = jest.fn();
jest.mock('expo-router', () => ({ useRouter: () => ({ push: mockPush }), router: { push: jest.fn() } }));
jest.mock('@/lib/auth', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA', defaultCurrency: 'CAD' } }) }));

const budget = {
  id: 'b1', scope: 'PERSONAL', categoryId: 'c1', categoryName: 'Groceries', amount: '400.00', currency: 'CAD', warnAtPercent: 80,
  monthStart: '2026-12-01', monthEnd: '2026-12-31', spent: '352.40', remaining: '47.60', percentUsed: 88, state: 'NEARING',
  summary: 'You’ve used 88% of this budget. $47.60 left.', editable: true,
};
const goal = {
  id: 'g1', scope: 'PERSONAL', name: 'Emergency fund', targetAmount: '3000.00', currency: 'CAD', targetDate: null,
  plannedMonthlyContribution: null, savedAmount: '1200.00', remainingAmount: '1800.00', percentComplete: 40, reached: false,
  contributedThisMonth: '0.00', suggestedMonthly: null, recentContributions: [], editable: true,
};
const report = {
  currency: 'CAD', from: '2026-07-01', to: '2026-12-31', month: '2026-12', otherCurrenciesExcluded: false, hasData: true,
  months: [
    { month: '2026-11', income: '4200.00', spent: '3550.50', net: '649.50', partial: false },
    { month: '2026-12', income: '2100.00', spent: '1840.25', net: '259.75', partial: true },
  ],
  categories: [{ categoryId: 'c1', name: 'Housing', color: '#315641', amount: '1450.00', percent: 76 }],
  trends: [],
  ownership: { yourPrivate: '400.00', yourShared: '1440.25', householdShared: null, householdName: null },
};

jest.mock('@/lib/api', () => ({
  api: {
    budgets: { list: async () => [budget] },
    goals: { list: async () => [goal], contribute: (...a: unknown[]) => mockContribute(...a) },
    reports: async () => report,
    accounts: { list: async () => [], create: (...a: unknown[]) => mockCreateAccount(...a) },
  },
}));

async function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  mockContribute.mockReset().mockResolvedValue(goal);
  mockCreateAccount.mockReset().mockResolvedValue({});
});

test('plan shows budgets in words and adds to a goal', async () => {
  await wrap(<PlanScreen />);
  expect(await screen.findByText('You’ve used 88% of this budget. $47.60 left.')).toBeTruthy();
  expect(screen.getByLabelText('Groceries: You’ve used 88% of this budget. $47.60 left.')).toBeTruthy();
  expect(await screen.findByText('Emergency fund')).toBeTruthy();

  await fireEvent.press(screen.getByText('Add to Emergency fund'));
  await fireEvent.press(screen.getByText('Add'));
  expect(await screen.findByText('Enter an amount')).toBeTruthy();
  expect(mockContribute).not.toHaveBeenCalled();

  await fireEvent.changeText(screen.getByLabelText('Amount to add to Emergency fund'), '$50');
  await fireEvent.press(screen.getByText('Add'));
  await waitFor(() => expect(mockContribute).toHaveBeenCalledWith('g1', { amount: '50', contributedOn: expect.any(String) }));
});

test('reports state every number in text', async () => {
  await wrap(<ReportsScreen />);
  expect(await screen.findByText('Dec 2026 (so far)')).toBeTruthy();
  expect(screen.getByLabelText('Nov 2026: income $4,200.00, spending $3,550.50')).toBeTruthy();
  expect(screen.getByLabelText('Housing: $1,450.00, 76 percent')).toBeTruthy();
  expect(screen.getByText('Just you: $400.00')).toBeTruthy();
});

test('accounts: validates, then creates with the user’s currency', async () => {
  await wrap(<AccountsScreen />);
  await fireEvent.press(await screen.findByText('Add an account'));
  await fireEvent.press(screen.getByText('Save account'));
  expect(await screen.findByText('Name this account')).toBeTruthy();
  await fireEvent.changeText(screen.getByLabelText('Account name'), 'Everyday chequing');
  await fireEvent.changeText(screen.getByLabelText('Current balance'), '1,840.00');
  await fireEvent.press(screen.getByText('Save account'));
  await waitFor(() => expect(mockCreateAccount).toHaveBeenCalledWith(expect.objectContaining({
    name: 'Everyday chequing', type: 'CHEQUING', currency: 'CAD', currentBalance: '1840.00', includeInAvailable: true,
  })));
});
