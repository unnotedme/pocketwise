import type { AffordResult, RecurringSuggestion, SettleUp } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SettleUpCard } from '@/components/household/settle-up';
import { RecurringSuggestions } from '@/components/finance/recurring-suggestions';
import { AffordCheck } from './afford-check';

const afford = vi.fn();
const dismiss = vi.fn();
const recordSettlement = vi.fn();
let suggestions: RecurringSuggestion[] = [];
let settleUp: SettleUp;

vi.mock('@/lib/api', () => ({
  api: {
    forecast: { afford: (...a: unknown[]) => afford(...a) },
    recurring: { suggestions: async () => suggestions, dismiss: (...a: unknown[]) => dismiss(...a), restore: vi.fn() },
    household: { settleUp: async () => settleUp, recordSettlement: (...a: unknown[]) => recordSettlement(...a), removeSettlement: vi.fn() },
    accounts: { list: async () => [] },
    categories: { list: async () => [] },
  },
}));
vi.mock('@/lib/auth-context', () => ({ useAuth: () => ({ user: { id: 'u1', timezone: 'America/Halifax', locale: 'en-CA' } }) }));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

const base: AffordResult = {
  verdict: 'COMFORTABLE', amount: '400.00', date: '2026-12-23', description: 'New tires', currency: 'CAD',
  lowestWithout: '500.00', lowestWithoutDate: '2026-12-28', lowestWith: '100.00', lowestWithDate: '2026-12-28',
  firstBelowZero: null, shortfall: null, cushion: '100.00', availableToSpend: '500.00', availableAfter: '100.00',
  nextPayday: '2027-01-02', betterDate: null, everydayPerDay: null,
};

describe('AffordCheck', () => {
  beforeEach(() => afford.mockReset());

  it('checks the amount before asking the server', async () => {
    wrap(<AffordCheck />);
    await userEvent.type(screen.getByLabelText('Amount'), 'lots');
    await userEvent.click(screen.getByRole('button', { name: 'Check' }));
    expect(screen.getByText('Enter an amount like 250 or 249.99.')).toBeInTheDocument();
    expect(afford).not.toHaveBeenCalled();
  });

  it('explains a comfortable purchase with its effect on available to spend', async () => {
    afford.mockResolvedValue(base);
    wrap(<AffordCheck />);
    await userEvent.type(screen.getByLabelText('Amount'), '$400');
    await userEvent.type(screen.getByLabelText('What is it? (optional)'), 'New tires');
    await userEvent.click(screen.getByRole('button', { name: 'Check' }));
    expect(await screen.findByText('Looks comfortable')).toBeInTheDocument();
    expect(afford).toHaveBeenCalledWith(expect.objectContaining({ amount: '400', description: 'New tires', includeEveryday: true }));
    expect(screen.getByText(/would go from \$500\.00 to \$100\.00/)).toBeInTheDocument();
  });

  it('says calmly when it would run short and when it would fit', async () => {
    afford.mockResolvedValue({ ...base, verdict: 'SHORT', shortfall: '500.00', firstBelowZero: '2026-12-23', betterDate: '2027-01-02', lowestWith: '-500.00' });
    wrap(<AffordCheck />);
    await userEvent.type(screen.getByLabelText('Amount'), '1000');
    await userEvent.click(screen.getByRole('button', { name: 'Check' }));
    expect(await screen.findByText('Not quite yet')).toBeInTheDocument();
    expect(screen.getByText(/about \$500\.00 short/)).toBeInTheDocument();
    expect(screen.getByText(/after payday, it would fit comfortably/)).toBeInTheDocument();
  });
});

describe('RecurringSuggestions', () => {
  it('renders nothing without suggestions', async () => {
    suggestions = [];
    const { container } = wrap(<RecurringSuggestions />);
    await new Promise((r) => setTimeout(r, 20));
    expect(container).toBeEmptyDOMElement();
  });

  it('lists repeating charges and lets you say “Not a bill”', async () => {
    suggestions = [{
      merchantKey: 'netflix', name: 'Netflix', frequency: 'MONTHLY', typicalAmount: '16.99', amountVaries: false,
      lastDate: '2026-12-14', nextDate: '2027-01-14', count: 5, categoryId: null, monthlyEstimate: '16.99', currency: 'CAD', transactionIds: [],
    }];
    dismiss.mockResolvedValue(undefined);
    wrap(<RecurringSuggestions />);
    expect(await screen.findByText('Netflix')).toBeInTheDocument();
    expect(screen.getByText(/\$16\.99 every month · seen 5 times/)).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Netflix is not a bill' }));
    expect(dismiss).toHaveBeenCalledWith('netflix');
    expect(await screen.findByText(/We won’t suggest Netflix again/)).toBeInTheDocument();
  });
});

describe('SettleUpCard', () => {
  beforeEach(() => {
    settleUp = {
      currency: 'CAD',
      sharedTransactionCount: 3,
      members: [
        { userId: 'u1', name: 'Alex', currentMember: true, paid: '60.00', share: '80.00', settledOut: '0.00', settledIn: '0.00', net: '-20.00' },
        { userId: 'u2', name: 'Blair', currentMember: true, paid: '100.00', share: '80.00', settledOut: '0.00', settledIn: '0.00', net: '20.00' },
      ],
      suggested: [{ fromUserId: 'u1', fromName: 'Alex', toUserId: 'u2', toName: 'Blair', amount: '20.00' }],
      recentSettlements: [],
    };
  });

  it('shows who owes whom and records the suggested payment', async () => {
    recordSettlement.mockResolvedValue({
      id: 's1', fromUserId: 'u1', fromName: 'Alex', toUserId: 'u2', toName: 'Blair', amount: '20.00', currency: 'CAD',
      settledOn: '2026-12-23', note: null, recordedByUserId: 'u1', canDelete: true,
    });
    wrap(<SettleUpCard me="u1" />);
    expect(await screen.findByText('Blair', { selector: 'span' })).toBeInTheDocument();
    expect(screen.getByText('Owes $20.00')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Record payment' }));
    expect(screen.getByLabelText('Amount')).toHaveValue('20.00');
    await userEvent.click(screen.getAllByRole('button', { name: 'Record payment' }).at(-1)!);
    await waitFor(() => expect(recordSettlement).toHaveBeenCalledWith(expect.objectContaining({ fromUserId: 'u1', toUserId: 'u2', amount: '20.00' })));
    expect(await screen.findByText('Recorded: you paid Blair $20.00.')).toBeInTheDocument();
  });

  it('says when everyone is square', async () => {
    settleUp = { ...settleUp, suggested: [] };
    wrap(<SettleUpCard me="u1" />);
    expect(await screen.findByText('You’re all square.')).toBeInTheDocument();
  });
});
