import type { HouseholdMemberSummary, MyHousehold } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ProgressBar } from '@/components/plans/progress-bar';
import { ContributionCalculator } from './contribution-calculator';
import { ShareCheckbox } from './share-fields';

const contributions = vi.fn();
let mine: MyHousehold = { household: null, invitations: [], emailVerified: true };
vi.mock('@/lib/api', () => ({
  api: {
    household: {
      mine: async () => mine,
      contributions: (...a: unknown[]) => contributions(...a),
    },
  },
}));
vi.mock('@/lib/auth-context', () => ({ useAuth: () => ({ user: { id: 'u1', timezone: 'America/Halifax', locale: 'en-CA' } }) }));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

const members: HouseholdMemberSummary[] = [
  { userId: 'u1', displayName: 'Alex', role: 'OWNER', me: true, sharedSpent: '0.00', sharedIncomeMonthly: '3000.00', billsResponsibleMonthly: '0.00' },
  { userId: 'u2', displayName: 'Blair', role: 'MEMBER', me: false, sharedSpent: '0.00', sharedIncomeMonthly: '1000.00', billsResponsibleMonthly: '0.00' },
];

describe('ShareCheckbox', () => {
  beforeEach(() => {
    mine = { household: null, invitations: [], emailVerified: true };
  });

  it('is hidden for people who are not in a household', async () => {
    const { container } = wrap(<ShareCheckbox ownership="PRIVATE" onChange={() => {}} noun="bill" />);
    await new Promise((r) => setTimeout(r, 20));
    expect(container).toBeEmptyDOMElement();
  });

  it('names the household and reports the new ownership', async () => {
    mine = {
      household: { id: 'h', name: 'Maple Street', currency: 'CAD', myRole: 'OWNER', members: [], pendingInvitations: [], createdAt: '' },
      invitations: [],
      emailVerified: true,
    };
    const onChange = vi.fn();
    wrap(<ShareCheckbox ownership="PRIVATE" onChange={onChange} noun="bill" />);
    await userEvent.click(await screen.findByLabelText('Share this bill with Maple Street'));
    expect(onChange).toHaveBeenCalledWith('SHARED');
  });
});

describe('ContributionCalculator', () => {
  it('sends the chosen split and shows each share with its arithmetic', async () => {
    contributions.mockResolvedValue({
      method: 'INCOME',
      total: '2000.00',
      currency: 'CAD',
      totalSource: 'The amount you entered',
      basis: 'NET',
      members: [
        { userId: 'u1', displayName: 'Alex', amount: '1500.00', percent: '75%', basisAmount: '3000.00', explanation: '$3,000.00 of $4,000.00 income' },
        { userId: 'u2', displayName: 'Blair', amount: '500.00', percent: '25%', basisAmount: '1000.00', explanation: '$1,000.00 of $4,000.00 income' },
      ],
      steps: ['Combined take-home income: $4,000.00'],
      notes: [],
    });
    wrap(<ContributionCalculator members={members} currency="CAD" sharedBillsMonthly="1800.00" />);
    await userEvent.click(screen.getByLabelText('By income'));
    await userEvent.type(screen.getByLabelText('Monthly total to split'), '$2,000');
    await userEvent.click(screen.getByRole('button', { name: 'Calculate' }));
    await waitFor(() => expect(contributions).toHaveBeenCalledWith({ method: 'INCOME', total: '2000', basis: 'NET', shares: undefined }));
    expect(await screen.findByText('$1,500.00')).toBeInTheDocument();
    expect(screen.getByText('Combined take-home income: $4,000.00')).toBeInTheDocument();
  });

  it('asks for each member’s percentage', async () => {
    contributions.mockReset().mockRejectedValue(new Error('x'));
    wrap(<ContributionCalculator members={members} currency="CAD" sharedBillsMonthly="1800.00" />);
    await userEvent.click(screen.getByLabelText('Custom percentages'));
    await userEvent.type(screen.getByLabelText('Alex (you)'), '60');
    await userEvent.type(screen.getByLabelText('Blair'), '40%');
    await userEvent.click(screen.getByRole('button', { name: 'Calculate' }));
    await waitFor(() =>
      expect(contributions).toHaveBeenCalledWith({
        method: 'PERCENT',
        total: undefined,
        basis: undefined,
        shares: [{ userId: 'u1', value: '60' }, { userId: 'u2', value: '40' }],
      }),
    );
  });
});

describe('ProgressBar', () => {
  it('exposes the value to assistive tech and caps the bar at 100%', () => {
    render(<ProgressBar percent={130} label="Groceries: 130% used" tone="over" />);
    const bar = screen.getByRole('progressbar', { name: 'Groceries: 130% used' });
    expect(bar).toHaveAttribute('aria-valuenow', '100');
  });
});
