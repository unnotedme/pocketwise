import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import { Alert } from 'react-native';
import { TransactionEditor } from '../app/transaction/[id]';

const mockUpdate = jest.fn();
const mockRemove = jest.fn();
jest.mock('expo-router', () => ({ useRouter: () => ({ back: jest.fn() }), useLocalSearchParams: () => ({ id: 't1' }) }));
jest.mock('@/lib/auth', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA' } }) }));
jest.mock('@/lib/api', () => ({
  api: {
    categories: { list: async () => [
      { id: 'c3', name: 'Groceries', kind: 'EXPENSE', archived: false },
      { id: 'c4', name: 'Dining out', kind: 'EXPENSE', archived: false },
      { id: 'i1', name: 'Salary & wages', kind: 'INCOME', archived: false },
    ] },
    transactions: { update: (...a: unknown[]) => mockUpdate(...a), remove: (...a: unknown[]) => mockRemove(...a) },
  },
}));

const base = {
  id: 't1', description: 'Corner store', amount: '18.40', currency: 'CAD', direction: 'DEBIT', transactionDate: '2026-12-18',
  accountId: 'a1', transferAccountId: null, categoryId: 'c3', paymentMethod: null, status: 'POSTED', source: 'MANUAL', notes: null,
  link: null, createdAt: '2026-12-18T12:00:00Z', ownership: 'PRIVATE', ownerUserId: 'u1', ownerName: null, categoryName: 'Groceries',
  editable: true, fromBank: false, bankMatched: false,
} as const;

async function wrap(t: typeof base | (Omit<typeof base, 'fromBank'> & { fromBank: boolean }), onDone = jest.fn()) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  await render(<QueryClientProvider client={qc}><TransactionEditor t={t as never} onDone={onDone} /></QueryClientProvider>);
  return onDone;
}

beforeEach(() => {
  mockUpdate.mockReset().mockResolvedValue({});
  mockRemove.mockReset().mockResolvedValue(undefined);
});

test('edits amount and category, keeping everything else', async () => {
  const onDone = await wrap(base);
  await fireEvent.changeText(screen.getByLabelText('Amount'), 'abc');
  await fireEvent.press(screen.getByText('Save changes'));
  expect(mockUpdate).not.toHaveBeenCalled();

  await fireEvent.changeText(screen.getByLabelText('Amount'), '21.15');
  await fireEvent.press(await screen.findByText('Dining out'));
  expect(screen.queryByText('Salary & wages')).toBeNull();
  await fireEvent.press(screen.getByText('Save changes'));
  await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith('t1', expect.objectContaining({
    amount: '21.15', categoryId: 'c4', transactionDate: '2026-12-18', accountId: 'a1', direction: 'DEBIT',
  })));
  expect(onDone).toHaveBeenCalled();
});

test('bank transactions keep the bank amount and cannot be deleted here', async () => {
  await wrap({ ...base, fromBank: true });
  expect(screen.queryByLabelText('Amount')).toBeNull();
  expect(screen.getByText('Amount $18.40, as reported by your bank.')).toBeTruthy();
  expect(screen.queryByText('Delete transaction')).toBeNull();
});

test('delete asks first', async () => {
  const alert = jest.spyOn(Alert, 'alert').mockImplementation((_t, _m, buttons) => {
    void buttons?.find((b) => b.text === 'Delete')?.onPress?.();
  });
  const onDone = await wrap(base);
  await fireEvent.press(screen.getByText('Delete transaction'));
  expect(alert).toHaveBeenCalledWith('Delete this transaction?', expect.stringContaining('Corner store, $18.40'), expect.any(Array));
  await waitFor(() => expect(mockRemove).toHaveBeenCalledWith('t1'));
  expect(onDone).toHaveBeenCalled();
});
