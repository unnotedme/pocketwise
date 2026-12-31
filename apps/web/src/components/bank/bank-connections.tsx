'use client';

import { syncedLabel, type BankConnection, type BankStatus, type ConnectionStatus } from '@pocketwise/types';
import { FlaskConical, Link2, RefreshCw, Unplug } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useBankConnections, useBankStatus, useInvalidateFinance } from '@/lib/queries';
import { cn } from '@/lib/utils';
import { ConnectBankDialog } from './connect-bank-dialog';

const STATUS: Record<ConnectionStatus, { label: string; className: string }> = {
  ACTIVE: { label: 'Connected', className: 'bg-success/15 text-success' },
  NEEDS_REAUTH: { label: 'Needs you to sign in', className: 'bg-warning/20 text-text-primary' },
  ERROR: { label: 'Sync paused', className: 'bg-warning/20 text-text-primary' },
  REVOKED: { label: 'Disconnected', className: 'bg-text-primary/5 text-text-secondary' },
};

/** The "Connect a bank" button: hidden when the server has bank linking off. */
export function ConnectBankButton({ variant = 'outline', onConnected }: {
  variant?: 'outline' | 'primary' | 'secondary';
  onConnected?: (connection: BankConnection) => void;
}) {
  const { data: status } = useBankStatus();
  const [open, setOpen] = useState(false);
  if (!status?.available) return null;
  const full = status.connectionCount >= status.maxConnections;
  return (
    <>
      <Button variant={variant} onClick={() => setOpen(true)} disabled={!status.emailVerified || full}>
        <Link2 className="h-4 w-4" aria-hidden /> Connect a bank
      </Button>
      <ConnectBankDialog open={open} onOpenChange={setOpen} status={status} onConnected={onConnected} />
    </>
  );
}

/** Bank connections on the Accounts page. Renders nothing when bank linking is off and nothing is connected. */
export function BankConnections() {
  const { data: status } = useBankStatus();
  const { data: connections, error } = useBankConnections(!!status);
  const invalidate = useInvalidateFinance();
  // When a background sync finishes, refresh the balances and transactions shown elsewhere too.
  const synced = connections?.map((c) => c.lastSyncedAt).join();
  const lastSynced = useRef(synced);
  useEffect(() => {
    if (lastSynced.current !== undefined && lastSynced.current !== synced) void invalidate();
    lastSynced.current = synced;
  }, [synced, invalidate]);
  if (!status) return null;
  const list = connections ?? [];
  return (
    <section aria-labelledby="bank-connections" className="mb-6 flex flex-col gap-3">
      {(list.length > 0 || status.available) && (
        <h2 id="bank-connections" className="text-lg">Bank connections</h2>
      )}
      {status.available && !status.emailVerified && (
        <Alert>Confirm your email address to connect a bank. Everything else works without it.</Alert>
      )}
      {status.available && list.length === 0 && status.emailVerified && (
        <p className="text-sm text-text-secondary">
          Optional: connect a bank to bring in balances and transactions automatically. You can keep tracking by hand
          either way.
        </p>
      )}
      {error && <Alert tone="error">We couldn’t load your bank connections. Please try again.</Alert>}
      {list.length > 0 && (
        <ul className="grid gap-3">
          {list.map((c) => (
            <ConnectionCard key={c.id} connection={c} status={status} />
          ))}
        </ul>
      )}
    </section>
  );
}

function ConnectionCard({ connection: c, status }: { connection: BankConnection; status: BankStatus }) {
  const invalidate = useInvalidateFinance();
  const [busy, setBusy] = useState<'sync' | 'new-activity' | 'require-login' | null>(null);
  const [note, setNote] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const [reconnecting, setReconnecting] = useState(false);
  const [disconnecting, setDisconnecting] = useState(false);
  const s = STATUS[c.status];

  async function run(kind: 'sync' | 'new-activity' | 'require-login') {
    setBusy(kind);
    setNote(null);
    try {
      const r = kind === 'sync' ? await api.bank.sync(c.id) : await api.bank.mock(c.id, kind);
      await invalidate();
      const changes = r.added + r.updated + r.removed + r.matched;
      if (r.connection.status === 'ACTIVE') {
        setNote({
          tone: 'success',
          text: changes === 0 ? 'Up to date.' : `Up to date: ${summary(r.added, r.updated, r.matched, r.removed)}.`,
        });
      }
    } catch (e) {
      setNote({ tone: 'error', text: applyApiError(e) });
    } finally {
      setBusy(null);
    }
  }

  return (
    <li>
      <Card className="flex flex-col gap-3 p-4">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h3 className="font-semibold">{c.institutionName}</h3>
              <Badge className={s.className}>{s.label}</Badge>
              {c.mock && (
                <Badge className="border border-dashed border-border bg-background text-text-secondary">
                  <FlaskConical className="mr-1 inline h-3.5 w-3.5" aria-hidden />
                  Test data
                </Badge>
              )}
            </div>
            <p className="mt-1 text-sm text-text-secondary">
              {syncedLabel(c.lastSyncedAt)}
              {c.accounts.length > 0 && ` · ${c.accounts.map((a) => a.name).join(', ')}`}
            </p>
          </div>
          <div className="flex flex-wrap gap-2 sm:justify-end">
            {c.status === 'NEEDS_REAUTH' ? (
              <Button size="sm" onClick={() => setReconnecting(true)}>
                Reconnect
              </Button>
            ) : (
              <Button size="sm" variant="outline" loading={busy === 'sync'} onClick={() => run('sync')}>
                <RefreshCw className="h-4 w-4" aria-hidden /> Sync now
              </Button>
            )}
            <Button size="sm" variant="ghost" onClick={() => setDisconnecting(true)}>
              <Unplug className="h-4 w-4" aria-hidden /> Disconnect
            </Button>
          </div>
        </div>
        {c.message && <Alert>{c.message}</Alert>}
        <div aria-live="polite">{note && <Alert tone={note.tone}>{note.text}</Alert>}</div>
        {c.mock && (
          <details className="rounded-md border border-dashed border-border px-3 py-2 text-sm">
            <summary className="cursor-pointer font-medium">Development tools (mock bank only)</summary>
            <div className="mt-2 flex flex-wrap gap-2">
              <Button size="sm" variant="secondary" loading={busy === 'new-activity'} onClick={() => run('new-activity')}>
                Simulate new activity
              </Button>
              <Button size="sm" variant="secondary" loading={busy === 'require-login'} onClick={() => run('require-login')}>
                Simulate “sign in again”
              </Button>
            </div>
          </details>
        )}
      </Card>
      <ConnectBankDialog open={reconnecting} onOpenChange={setReconnecting} status={status} reconnect={c} />
      <DisconnectDialog connection={c} open={disconnecting} onOpenChange={setDisconnecting} />
    </li>
  );
}

function summary(added: number, updated: number, matched: number, removed: number): string {
  const parts: string[] = [];
  if (added) parts.push(`${added} new`);
  if (updated) parts.push(`${updated} updated`);
  if (matched) parts.push(`${matched} matched to ones you entered`);
  if (removed) parts.push(`${removed} removed by the bank`);
  return parts.join(', ');
}

function DisconnectDialog({ connection: c, open, onOpenChange }: {
  connection: BankConnection;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const invalidate = useInvalidateFinance();
  const [deleteImported, setDeleteImported] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      {open && (
        <DialogContent
          title={`Disconnect ${c.institutionName}?`}
          description="We’ll revoke our access and delete the stored access key. Syncing stops."
        >
          <fieldset className="flex flex-col gap-2">
            <legend className="mb-2 text-sm font-medium">What should happen to what was imported?</legend>
            {[
              {
                value: false,
                title: 'Keep it',
                hint: 'Accounts stay as accounts you update by hand, starting from the last balance your bank reported.',
              },
              {
                value: true,
                title: 'Remove it',
                hint: 'Delete transactions that came from this bank and archive its accounts. Transactions you entered yourself are kept.',
              },
            ].map((o) => (
              <label
                key={String(o.value)}
                className={cn(
                  'flex cursor-pointer gap-3 rounded-md border p-3',
                  deleteImported === o.value ? 'border-primary bg-primary-light/40' : 'border-border',
                )}
              >
                <input
                  type="radio"
                  name={`disconnect-${c.id}`}
                  className="mt-1 h-5 w-5 accent-[var(--color-primary)]"
                  checked={deleteImported === o.value}
                  onChange={() => setDeleteImported(o.value)}
                />
                <span>
                  <span className="block text-sm font-medium">{o.title}</span>
                  <span className="block text-sm text-text-secondary">{o.hint}</span>
                </span>
              </label>
            ))}
          </fieldset>
          {error && <Alert tone="error" className="mt-3">{error}</Alert>}
          <div className="mt-4 flex justify-end gap-2">
            <Button variant="ghost" onClick={() => onOpenChange(false)}>
              Cancel
            </Button>
            <Button
              variant={deleteImported ? 'danger' : 'primary'}
              loading={busy}
              onClick={async () => {
                setBusy(true);
                setError(null);
                try {
                  await api.bank.disconnect(c.id, deleteImported);
                  await invalidate();
                  onOpenChange(false);
                } catch (e) {
                  setError(applyApiError(e));
                } finally {
                  setBusy(false);
                }
              }}
            >
              Disconnect
            </Button>
          </div>
        </DialogContent>
      )}
    </Dialog>
  );
}
