import type { Account, Dashboard } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { balanceLabel } from '@/lib/format';
import { Amount } from './amount';
import { AvailableToSpendCard } from './available-to-spend';
import { QuickAddForm } from './quick-add';

const create = vi.fn();
vi.mock('@/lib/api', () => ({
  api: {
    transactions: { create: (...a: unknown[]) => create(...a) },
    categories: { list: async () => [] },
    accounts: {
      list: async (): Promise<Partial<Account>[]> => [
        { id: '7c9e6679-7425-40de-944b-e07fc1f90ae7', name: 'Chequing', archived: false, includeInAvailable: true, type: 'CHEQUING', currency: 'CAD' },
      ],
    },
  },
}));
vi.mock('@/lib/auth-context', () => ({ useAuth: () => ({ user: { timezone: 'America/Halifax', locale: 'en-CA', defaultCurrency: 'CAD' } }) }));
vi.mock('next/link', () => ({ default: ({ children, href }: { children: ReactNode; href: string }) => <a href={href}>{children}</a> }));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

describe('money display', () => {
  it('labels liabilities as owed instead of showing a negative', () => {
    expect(balanceLabel('-320.00', 'CAD', true)).toBe('$320.00 owed');
    expect(balanceLabel('1250.50', 'CAD', false)).toBe('$1,250.50');
  });

  it('marks income with a plus and never colours spending as an error', () => {
    const { rerender } = render(<Amount value="12.30" currency="CAD" direction="CREDIT" />);
    expect(screen.getByText('+$12.30')).toHaveClass('text-success');
    rerender(<Amount value="12.30" currency="CAD" direction="DEBIT" />);
    expect(screen.getByText('$12.30').className).not.toMatch(/danger/);
  });
});

describe('AvailableToSpendCard', () => {
  const base = {
    currency: 'CAD',
    availableToSpend: {
      amount: '700.00',
      includedBalance: '1000.00',
      billsDue: '300.00',
      overdueBills: '0.00',
      billCount: 2,
      plannedSavings: '0.00',
      billsThrough: '2026-12-24',
      basis: 'NEXT_PAYDAY',
      nextPayday: { date: '2026-12-25', sourceName: 'Paycheque', amount: '1500.00' },
    },
  } as unknown as Dashboard;

  it('shows the arithmetic behind the estimate', () => {
    render(<AvailableToSpendCard data={base} />);
    expect(screen.getAllByText('$700.00')).toHaveLength(2);
    expect(screen.getByText('How is this calculated?')).toBeInTheDocument();
    expect(screen.getByText('$1,000.00')).toBeInTheDocument();
    expect(screen.getByText('−$300.00')).toBeInTheDocument();
    expect(screen.getByText(/Expected income isn’t added/)).toBeInTheDocument();
  });

  it('asks for an account instead of showing a made-up number', () => {
    render(<AvailableToSpendCard data={{ ...base, availableToSpend: { ...base.availableToSpend, amount: null } }} />);
    expect(screen.getByText('Add an account to see this')).toBeInTheDocument();
    expect(screen.queryByText('How is this calculated?')).not.toBeInTheDocument();
  });
});

describe('QuickAddForm', () => {
  beforeEach(() => create.mockReset());

  it('validates before calling the API', async () => {
    wrap(<QuickAddForm onDone={vi.fn()} />);
    await userEvent.click(screen.getByRole('button', { name: 'Add expense' }));
    expect(await screen.findByLabelText('Amount')).toHaveAttribute('aria-invalid', 'true');
    expect(create).not.toHaveBeenCalled();
  });

  it('strips formatting, sends a decimal string and defaults to the everyday account', async () => {
    create.mockResolvedValue({ id: 't1' });
    const onDone = vi.fn();
    wrap(<QuickAddForm onDone={onDone} />);
    await waitFor(() => expect(screen.getByLabelText('Account (optional)')).toHaveValue('7c9e6679-7425-40de-944b-e07fc1f90ae7'));
    await userEvent.type(screen.getByLabelText('Amount'), '$1,234.5');
    await userEvent.type(screen.getByLabelText('What for?'), 'Groceries');
    await userEvent.click(screen.getByRole('button', { name: 'Add expense' }));
    await waitFor(() => expect(onDone).toHaveBeenCalledWith('Groceries'));
    expect(create).toHaveBeenCalledWith({ amount: '1234.5', description: 'Groceries', categoryId: null, accountId: '7c9e6679-7425-40de-944b-e07fc1f90ae7' });
  });
});
