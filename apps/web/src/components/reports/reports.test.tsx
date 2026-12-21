import type { Report } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import ReportsPage from '@/app/(app)/reports/page';
import { IncomeSpendingChart, niceMax, spreadLabels } from './charts';

vi.mock('next/link', () => ({
  default: ({ children, href }: { children: ReactNode; href: string }) => <a href={href}>{children}</a>,
}));
vi.mock('@/lib/format', async (orig) => ({
  ...(await orig<typeof import('@/lib/format')>()),
  useToday: () => '2026-12-20',
  useLocale: () => 'en-CA',
}));

const report: Report = {
  currency: 'CAD',
  from: '2026-10-01',
  to: '2026-12-31',
  month: '2026-12',
  otherCurrenciesExcluded: false,
  hasData: true,
  months: [
    { month: '2026-10', income: '4200.00', spent: '3100.00', net: '1100.00', partial: false },
    { month: '2026-11', income: '4200.00', spent: '3550.50', net: '649.50', partial: false },
    { month: '2026-12', income: '2100.00', spent: '1840.25', net: '259.75', partial: true },
  ],
  categories: [
    { categoryId: 'c1', name: 'Housing', color: '#315641', amount: '1200.00', percent: 65 },
    { categoryId: 'c2', name: 'Groceries', color: '#48856A', amount: '640.25', percent: 35 },
  ],
  trends: [
    { categoryId: 'c1', name: 'Housing', color: '#315641', amounts: ['1200.00', '1200.00', '1200.00'] },
    { categoryId: 'c2', name: 'Groceries', color: '#48856A', amounts: ['520.00', '610.40', '640.25'] },
  ],
  ownership: { yourPrivate: '400.00', yourShared: '1440.25', householdShared: '2310.00', householdName: 'Home' },
};

const reports = vi.fn<(p?: unknown) => Promise<Report>>(async () => report);
vi.mock('@/lib/api', () => ({ api: { reports: (p: unknown) => reports(p) } }));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  reports.mockClear();
  reports.mockResolvedValue(report);
});

describe('niceMax', () => {
  it('rounds axes up to readable numbers', () => {
    expect(niceMax(0)).toBe(100);
    expect(niceMax(3550.5)).toBe(5000);
    expect(niceMax(1840)).toBe(2000);
    expect(niceMax(2400)).toBe(2500);
  });
});

describe('spreadLabels', () => {
  it('keeps line-end labels apart and inside the plot', () => {
    const out = spreadLabels([{ y: 200 }, { y: 199 }, { y: 198 }], 10, 200);
    expect(out.map((l) => l.y)).toEqual([168, 184, 200]);
    expect(spreadLabels([{ y: 50 }, { y: 120 }], 10, 200).map((l) => l.y)).toEqual([50, 120]);
  });
});

describe('IncomeSpendingChart', () => {
  it('summarises, labels identity in a legend and offers the same numbers as a table', async () => {
    const user = userEvent.setup();
    render(<IncomeSpendingChart months={report.months} currency="CAD" locale="en-CA" />);
    expect(screen.getByText(/Over 3 months: \$10,500\.00 in, \$8,490\.75 spent\./)).toBeInTheDocument();
    const legend = screen.getByRole('list', { name: 'Legend' });
    expect(within(legend).getByText('Income')).toBeInTheDocument();
    expect(within(legend).getByText('Spending')).toBeInTheDocument();

    // Keyboard focus on a month shows its numbers.
    fireEvent.focus(screen.getByLabelText(/^Nov 2026: income \$4,200\.00, spending \$3,550\.50/));
    expect(screen.getByRole('status')).toHaveTextContent('Difference$649.50');

    await user.click(screen.getByRole('button', { name: 'Show as table' }));
    const table = screen.getByRole('table', { name: 'Income and spending by month' });
    expect(within(table).getByRole('rowheader', { name: 'Dec 2026 (so far)' })).toBeInTheDocument();
    expect(within(table).getByText('$259.75')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Show as chart' })).toHaveAttribute('aria-pressed', 'true');
  });
});

describe('ReportsPage', () => {
  it('shows every report and refetches for another range', async () => {
    const user = userEvent.setup();
    wrap(<ReportsPage />);
    expect(await screen.findByText('Housing was the largest at $1,200.00 (65%).')).toBeInTheDocument();
    expect(screen.getByText('Home: everyone’s shared spending')).toBeInTheDocument();
    expect(screen.getByText('$2,310.00')).toBeInTheDocument();
    expect(screen.getByText('How your biggest categories changed')).toBeInTheDocument();
    expect(reports).toHaveBeenLastCalledWith({ month: '2026-12', months: 6 });

    await user.selectOptions(screen.getByLabelText('Compare over'), '12');
    expect(reports).toHaveBeenLastCalledWith({ month: '2026-12', months: 12 });
    await user.selectOptions(screen.getByLabelText('Month'), '2026-11');
    expect(reports).toHaveBeenLastCalledWith({ month: '2026-11', months: 12 });
  });

  it('is encouraging when there is nothing yet', async () => {
    reports.mockResolvedValue({ ...report, hasData: false, categories: [], trends: [] });
    wrap(<ReportsPage />);
    expect(await screen.findByText('Nothing to report yet')).toBeInTheDocument();
  });

  it('says when other currencies are left out', async () => {
    reports.mockResolvedValue({ ...report, otherCurrenciesExcluded: true });
    wrap(<ReportsPage />);
    expect(await screen.findByText(/Activity in other currencies isn’t included/)).toBeInTheDocument();
  });
});
