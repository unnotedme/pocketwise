'use client';

import {
  addMonths,
  endOfMonth,
  formatDate,
  startOfMonth,
  type Transaction,
  type TransactionDirection,
  type RecordScope,
  type TransactionFilter,
} from '@pocketwise/types';
import { ArrowLeftRight, Plus, Search, Upload, Wand2 } from 'lucide-react';
import Link from 'next/link';
import { useEffect, useMemo, useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { CategoryLabel, useCategoryMap } from '@/components/finance/category-label';
import { AccountSelect, CategorySelect } from '@/components/finance/pickers';
import { TransactionForm } from '@/components/finance/transaction-form';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { MonthNav } from '@/components/ui/month-nav';
import { PageHeader } from '@/components/ui/page-header';
import { Segmented } from '@/components/ui/segmented';
import { Select } from '@/components/ui/select';
import { Spinner } from '@/components/ui/spinner';
import { money, useLocale, useToday } from '@/lib/format';
import { useAccounts, useCategories, useMyHousehold, useTransactions } from '@/lib/queries';

const PAGE_SIZE = 50;

export default function TransactionsPage() {
  const today = useToday();
  const locale = useLocale();
  const [month, setMonth] = useState(startOfMonth(today));
  const [search, setSearch] = useState('');
  const [q, setQ] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [accountId, setAccountId] = useState('');
  const [direction, setDirection] = useState<'' | TransactionDirection>('');
  const [page, setPage] = useState(0);
  const [editing, setEditing] = useState<Transaction | 'new' | null>(null);
  const [scope, setScope] = useState<RecordScope>('MINE');
  const household = useMyHousehold().data?.household ?? null;
  const viewing = scope === 'HOUSEHOLD' && household ? 'HOUSEHOLD' : 'MINE';

  useEffect(() => {
    const t = setTimeout(() => setQ(search.trim()), 300);
    return () => clearTimeout(t);
  }, [search]);

  const filter: TransactionFilter = {
    from: month,
    to: endOfMonth(month),
    q: q || undefined,
    categoryId: categoryId && categoryId !== 'none' ? categoryId : undefined,
    uncategorized: categoryId === 'none' || undefined,
    accountId: accountId || undefined,
    direction: direction || undefined,
    scope: viewing,
    page,
    size: PAGE_SIZE,
  };
  const { data, isLoading, isFetching, error } = useTransactions(filter);
  const { data: categories = [] } = useCategories();
  const { data: accounts = [] } = useAccounts();
  const categoryMap = useCategoryMap(categories);
  const accountMap = useMemo(() => new Map(accounts.map((a) => [a.id, a])), [accounts]);

  const groups = useMemo(() => {
    const out: { date: string; items: Transaction[] }[] = [];
    for (const t of data?.items ?? []) {
      const last = out.at(-1);
      if (last && last.date === t.transactionDate) last.items.push(t);
      else out.push({ date: t.transactionDate, items: [t] });
    }
    return out;
  }, [data]);

  const resetPage = <T,>(set: (v: T) => void) => (v: T) => {
    set(v);
    setPage(0);
  };
  const filtered = Boolean(q || categoryId || accountId || direction);
  const monthLabel = formatDate(month, locale, { month: 'long', year: 'numeric' });

  return (
    <>
      <PageHeader
        title="Transactions"
        description="Everything you’ve recorded, newest first."
        actions={
          <>
            <Button asChild variant="ghost">
              <Link href="/transactions/import"><Upload className="h-4 w-4" aria-hidden /> Import statement</Link>
            </Button>
            <Button asChild variant="ghost">
              <Link href="/transactions/rules"><Wand2 className="h-4 w-4" aria-hidden /> Category rules</Link>
            </Button>
            <Button onClick={() => setEditing('new')}>
              <Plus className="h-4 w-4" aria-hidden /> Add transaction
            </Button>
          </>
        }
      />

      <div className="mb-6 flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <MonthNav
            label={monthLabel}
            onPrevious={() => resetPage(setMonth)(addMonths(month, -1))}
            onNext={() => resetPage(setMonth)(addMonths(month, 1))}
            nextDisabled={month >= startOfMonth(today)}
          />
          {household && (
            <Segmented
              legend="Show"
              hideLegend
              value={viewing}
              options={[
                { value: 'MINE', label: 'My transactions' },
                { value: 'HOUSEHOLD', label: `Shared in ${household.name}` },
              ]}
              onChange={(v) => resetPage(setScope)(v)}
            />
          )}
        </div>
        <div className="grid grid-cols-2 gap-2 lg:grid-cols-[minmax(0,1fr)_11rem_11rem_9rem]">
          <div className="relative col-span-2 lg:col-span-1">
            <Label htmlFor="tx-search" className="sr-only">Search</Label>
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-text-secondary" aria-hidden />
            <Input id="tx-search" type="search" className="pl-9" placeholder="Search descriptions" value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} />
          </div>
          <div>
            <Label htmlFor="tx-category" className="sr-only">Category</Label>
            <CategorySelect id="tx-category" categories={categories} kinds={['EXPENSE', 'INCOME']} emptyLabel="All categories" value={categoryId} onChange={(e) => resetPage(setCategoryId)(e.target.value)} />
          </div>
          <div>
            <Label htmlFor="tx-account" className="sr-only">Account</Label>
            <AccountSelect id="tx-account" accounts={accounts} emptyLabel="All accounts" value={accountId} onChange={(e) => resetPage(setAccountId)(e.target.value)} />
          </div>
          <div className="col-span-2 lg:col-span-1">
            <Label htmlFor="tx-direction" className="sr-only">Type</Label>
            <Select id="tx-direction" value={direction} onChange={(e) => resetPage(setDirection)(e.target.value as '' | TransactionDirection)}>
              <option value="">All types</option>
              <option value="DEBIT">Expenses</option>
              <option value="CREDIT">Income &amp; refunds</option>
              <option value="TRANSFER">Transfers</option>
            </Select>
          </div>
        </div>
        <div>
          <Button variant="link" size="sm" className="font-normal text-text-secondary" onClick={() => resetPage(setCategoryId)(categoryId === 'none' ? '' : 'none')}>
            {categoryId === 'none' ? 'Show all categories' : 'Show uncategorized only'}
          </Button>
        </div>
      </div>

      {error && <Alert tone="error">We couldn’t load transactions. Please try again.</Alert>}
      {isLoading && <Spinner label="Loading transactions" />}

      {data && data.totalItems === 0 && (
        <EmptyState
          icon={ArrowLeftRight}
          title={filtered ? 'No matches' : `Nothing recorded in ${monthLabel}`}
          description={filtered ? 'Try a different search or filter.' : 'Add an expense in a few seconds — just the amount and what it was for.'}
          action={!filtered && <Button onClick={() => setEditing('new')}>Add transaction</Button>}
        />
      )}

      {groups.length > 0 && (
        <div className={isFetching ? 'opacity-70 transition-opacity' : undefined}>
          {groups.map((g) => (
            <section key={g.date} aria-labelledby={`d-${g.date}`} className="mb-6">
              <h3 id={`d-${g.date}`} className="border-b border-border pb-1.5 text-xs font-medium text-text-secondary">
                {formatDate(g.date, locale, { weekday: 'long', month: 'long', day: 'numeric' })}
              </h3>
                <ul className="divide-y divide-border">
                  {g.items.map((t) => {
                    const account = t.accountId ? accountMap.get(t.accountId) : undefined;
                    const to = t.transferAccountId ? accountMap.get(t.transferAccountId) : undefined;
                    return (
                      <li key={t.id}>
                        <button
                          type="button"
                          onClick={() => setEditing(t)}
                          className="-mx-2 flex w-[calc(100%+1rem)] items-center cursor-pointer gap-3 rounded-sm px-2 py-2.5 text-left hover:bg-background focus-visible:bg-background"
                        >
                          <div className="min-w-0 flex-1">
                            <p className="truncate font-medium">{t.description}</p>
                            <div className="mt-0.5 flex flex-wrap items-center gap-x-3 gap-y-1 text-sm text-text-secondary">
                              {t.direction === 'TRANSFER' ? (
                                <span>{account?.name ?? 'Account'} → {to?.name ?? 'Account'}</span>
                              ) : (
                                t.categoryId && !categoryMap.get(t.categoryId) && t.categoryName ? (
                                  <span>{t.categoryName}</span>
                                ) : (
                                  <CategoryLabel category={t.categoryId ? categoryMap.get(t.categoryId) : null} />
                                )
                              )}
                              {account && t.direction !== 'TRANSFER' && <span>{account.name}</span>}
                              {t.link && <Badge>{t.link.type === 'BILL_PAYMENT' ? 'Bill payment' : 'Payday'}</Badge>}
                              {t.status === 'PENDING' && (
                                <Badge className="border border-dashed border-border bg-background text-text-secondary">Pending</Badge>
                              )}
                              {t.fromBank && t.editable && (
                                <Badge tone="neutral">
                                  {t.bankMatched ? 'Confirmed by bank' : 'From bank'}
                                </Badge>
                              )}
                              {t.ownership === 'SHARED' && (
                                <Badge tone="neutral">
                                  {t.editable ? 'Shared' : `Shared by ${t.ownerName ?? 'a member'}`}
                                </Badge>
                              )}
                            </div>
                          </div>
                          <Amount value={t.amount} currency={t.currency} direction={t.direction} className="font-medium" />
                          <span className="sr-only">{t.editable ? 'Edit' : 'View details'}</span>
                        </button>
                      </li>
                    );
                  })}
                </ul>
            </section>
          ))}
          {data && data.totalPages > 1 && (
            <nav className="flex items-center justify-between" aria-label="Pages">
              <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
              <span className="text-sm text-text-secondary">Page {page + 1} of {data.totalPages}</span>
              <Button variant="outline" size="sm" disabled={page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
            </nav>
          )}
        </div>
      )}

      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          editing !== 'new' && !editing.editable ? (
            <DialogContent title={editing.description} className="max-w-md">
              <SharedTransactionDetails t={editing} />
            </DialogContent>
          ) : (
            <DialogContent title={editing === 'new' ? 'Add a transaction' : 'Edit transaction'} className="max-w-xl">
              <TransactionForm transaction={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
            </DialogContent>
          )
        )}
      </Dialog>
    </>
  );
}

/** Another member's shared transaction: read-only, without their account details. */
function SharedTransactionDetails({ t }: { t: Transaction }) {
  const locale = useLocale();
  return (
    <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
      <dt className="text-text-secondary">Amount</dt>
      <dd className="font-semibold">{money(t.amount, t.currency)}</dd>
      <dt className="text-text-secondary">Date</dt>
      <dd>{formatDate(t.transactionDate, locale, { weekday: 'long', month: 'long', day: 'numeric' })}</dd>
      <dt className="text-text-secondary">Category</dt>
      <dd>{t.categoryName ?? 'Uncategorized'}</dd>
      <dt className="text-text-secondary">Added by</dt>
      <dd>{t.ownerName ?? 'A household member'}</dd>
      {t.notes && (
        <>
          <dt className="text-text-secondary">Notes</dt>
          <dd className="whitespace-pre-wrap">{t.notes}</dd>
        </>
      )}
      <dd className="col-span-2 mt-2 text-text-secondary">Only {t.ownerName ?? 'the person who added it'} can change this.</dd>
    </dl>
  );
}
