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
import { ArrowLeftRight, ChevronLeft, ChevronRight, Plus, Search, Upload, Wand2 } from 'lucide-react';
import Link from 'next/link';
import { useEffect, useMemo, useState } from 'react';
import { Amount } from '@/components/finance/amount';
import { CategoryLabel, useCategoryMap } from '@/components/finance/category-label';
import { AccountSelect, CategorySelect } from '@/components/finance/pickers';
import { TransactionForm } from '@/components/finance/transaction-form';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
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
            <Button asChild variant="secondary">
              <Link href="/transactions/import"><Upload className="h-4 w-4" aria-hidden /> Import statement</Link>
            </Button>
            <Button asChild variant="secondary">
              <Link href="/transactions/rules"><Wand2 className="h-4 w-4" aria-hidden /> Category rules</Link>
            </Button>
            <Button onClick={() => setEditing('new')}>
              <Plus className="h-4 w-4" aria-hidden /> Add transaction
            </Button>
          </>
        }
      />

      <Card className="mb-4 flex flex-col gap-4 p-4">
        {household && (
          <Segmented
            legend="Show"
            value={viewing}
            options={[
              { value: 'MINE', label: 'My transactions' },
              { value: 'HOUSEHOLD', label: `Shared in ${household.name}` },
            ]}
            onChange={(v) => resetPage(setScope)(v)}
          />
        )}
        <div className="flex items-center justify-between gap-2">
          <Button variant="ghost" size="icon" aria-label="Previous month" onClick={() => resetPage(setMonth)(addMonths(month, -1))}>
            <ChevronLeft className="h-5 w-5" aria-hidden />
          </Button>
          <h2 className="text-base font-semibold" aria-live="polite">{monthLabel}</h2>
          <Button
            variant="ghost"
            size="icon"
            aria-label="Next month"
            disabled={month >= startOfMonth(today)}
            onClick={() => resetPage(setMonth)(addMonths(month, 1))}
          >
            <ChevronRight className="h-5 w-5" aria-hidden />
          </Button>
        </div>
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="tx-search">Search</Label>
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-text-secondary" aria-hidden />
              <Input id="tx-search" type="search" className="pl-9" placeholder="Description" value={search} onChange={(e) => { setSearch(e.target.value); setPage(0); }} />
            </div>
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="tx-category">Category</Label>
            <CategorySelect id="tx-category" categories={categories} kinds={['EXPENSE', 'INCOME']} emptyLabel="All categories" value={categoryId} onChange={(e) => resetPage(setCategoryId)(e.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="tx-account">Account</Label>
            <AccountSelect id="tx-account" accounts={accounts} emptyLabel="All accounts" value={accountId} onChange={(e) => resetPage(setAccountId)(e.target.value)} />
          </div>
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="tx-direction">Type</Label>
            <Select id="tx-direction" value={direction} onChange={(e) => resetPage(setDirection)(e.target.value as '' | TransactionDirection)}>
              <option value="">All types</option>
              <option value="DEBIT">Expenses</option>
              <option value="CREDIT">Income &amp; refunds</option>
              <option value="TRANSFER">Transfers</option>
            </Select>
          </div>
        </div>
        <div>
          <Button variant="link" size="sm" onClick={() => resetPage(setCategoryId)(categoryId === 'none' ? '' : 'none')}>
            {categoryId === 'none' ? 'Show all categories' : 'Show uncategorized only'}
          </Button>
        </div>
      </Card>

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
            <section key={g.date} aria-labelledby={`d-${g.date}`} className="mb-4">
              <h3 id={`d-${g.date}`} className="mb-2 text-sm font-medium text-text-secondary">
                {formatDate(g.date, locale, { weekday: 'long', month: 'long', day: 'numeric' })}
              </h3>
              <Card className="p-0">
                <ul className="divide-y divide-border">
                  {g.items.map((t) => {
                    const account = t.accountId ? accountMap.get(t.accountId) : undefined;
                    const to = t.transferAccountId ? accountMap.get(t.transferAccountId) : undefined;
                    return (
                      <li key={t.id}>
                        <button
                          type="button"
                          onClick={() => setEditing(t)}
                          className="flex w-full items-center gap-3 px-4 py-3 text-left hover:bg-background focus-visible:bg-background"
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
                                <Badge className="border border-border bg-background text-text-secondary">
                                  {t.bankMatched ? 'Confirmed by bank' : 'From bank'}
                                </Badge>
                              )}
                              {t.ownership === 'SHARED' && (
                                <Badge className="border border-border bg-background text-text-secondary">
                                  {t.editable ? 'Shared' : `Shared by ${t.ownerName ?? 'a member'}`}
                                </Badge>
                              )}
                            </div>
                          </div>
                          <Amount value={t.amount} currency={t.currency} direction={t.direction} className="font-semibold" />
                          <span className="sr-only">{t.editable ? 'Edit' : 'View details'}</span>
                        </button>
                      </li>
                    );
                  })}
                </ul>
              </Card>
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
