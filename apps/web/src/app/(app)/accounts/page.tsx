'use client';

import { ACCOUNT_TYPE_LABELS, formatDate, type Account } from '@pocketwise/types';
import { Archive, ArchiveRestore, Landmark, Link2, Pencil, Plus } from 'lucide-react';
import { useState } from 'react';
import { BankConnections, ConnectBankButton } from '@/components/bank/bank-connections';
import { AccountForm } from '@/components/finance/account-form';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { balanceLabel, useLocale, useLocalDateOf } from '@/lib/format';
import { useAccounts, useInvalidateFinance } from '@/lib/queries';

export default function AccountsPage() {
  const { data: accounts, isLoading, error } = useAccounts();
  const invalidate = useInvalidateFinance();
  const [editing, setEditing] = useState<Account | 'new' | null>(null);
  const active = (accounts ?? []).filter((a) => !a.archived);
  const archived = (accounts ?? []).filter((a) => a.archived);

  return (
    <>
      <PageHeader
        title="Accounts"
        description="Balances you track by hand, and any you’ve chosen to connect to a bank. Connecting is always optional."
        actions={
          <div className="flex flex-wrap gap-2">
            <ConnectBankButton />
            <Button onClick={() => setEditing('new')}>
              <Plus className="h-4 w-4" aria-hidden /> Add account
            </Button>
          </div>
        }
      />
      {error && <Alert tone="error">We couldn’t load your accounts. Please try again.</Alert>}
      {isLoading && <Spinner label="Loading accounts" />}
      <BankConnections />
      {accounts && accounts.length === 0 && (
        <EmptyState
          icon={Landmark}
          title="Add your first account"
          description="Enter today’s balance from your banking app. Transactions you add afterwards keep it up to date."
          action={<Button onClick={() => setEditing('new')}>Add account</Button>}
        />
      )}
      {active.length > 0 && (
        <ul className="grid gap-3">
          {active.map((a) => (
            <AccountRow key={a.id} account={a} onEdit={() => setEditing(a)} onToggleArchive={async () => {
              await api.accounts.update(a.id, { archived: true });
              await invalidate();
            }} />
          ))}
        </ul>
      )}
      {archived.length > 0 && (
        <section className="mt-8" aria-labelledby="archived-accounts">
          <h2 id="archived-accounts" className="mb-3 text-lg">Archived</h2>
          <ul className="grid gap-3">
            {archived.map((a) => (
              <AccountRow key={a.id} account={a} onEdit={() => setEditing(a)} onToggleArchive={async () => {
                await api.accounts.update(a.id, { archived: false });
                await invalidate();
              }} />
            ))}
          </ul>
        </section>
      )}

      <Dialog open={editing !== null} onOpenChange={(o) => !o && setEditing(null)}>
        {editing !== null && (
          <DialogContent title={editing === 'new' ? 'Add an account' : `Edit ${editing.name}`} className="max-w-xl">
            <AccountForm account={editing === 'new' ? undefined : editing} onDone={() => setEditing(null)} />
          </DialogContent>
        )}
      </Dialog>
    </>
  );
}

function AccountRow({ account: a, onEdit, onToggleArchive }: { account: Account; onEdit: () => void; onToggleArchive: () => void }) {
  const localDate = useLocalDateOf();
  const locale = useLocale();
  return (
    <li>
      <Card className="flex flex-col gap-3 p-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h3 className="font-semibold">{a.name}</h3>
            <Badge className="border border-border bg-background text-text-secondary">{ACCOUNT_TYPE_LABELS[a.type]}</Badge>
            {a.includeInAvailable && !a.archived && <Badge>In available to spend</Badge>}
            {a.connectionId && (
              <Badge className="border border-border bg-background text-text-secondary">
                <Link2 className="mr-1 inline h-3.5 w-3.5" aria-hidden />
                Linked to bank
              </Badge>
            )}
          </div>
          <p className="mt-1 text-sm text-text-secondary">
            {[a.institutionName, a.mask ? `••${a.mask}` : null].filter(Boolean).join(' · ') || a.currency}
            {' · '}
            {a.connectionId ? 'as of last sync' : 'balance stated'} {formatDate(localDate(a.balanceStatedAt), locale)}
          </p>
        </div>
        <div className="flex items-center justify-between gap-2 sm:justify-end">
          <p className="text-lg font-semibold tabular-nums">{balanceLabel(a.currentBalance, a.currency, a.liability)}</p>
          <Button variant="ghost" size="icon" onClick={onEdit} aria-label={`Edit ${a.name}`}>
            <Pencil className="h-4 w-4" aria-hidden />
          </Button>
          <Button variant="ghost" size="icon" onClick={onToggleArchive} aria-label={`${a.archived ? 'Restore' : 'Archive'} ${a.name}`}>
            {a.archived ? <ArchiveRestore className="h-4 w-4" aria-hidden /> : <Archive className="h-4 w-4" aria-hidden />}
          </Button>
        </div>
      </Card>
    </li>
  );
}
