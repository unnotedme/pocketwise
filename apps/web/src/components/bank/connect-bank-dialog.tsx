'use client';

import { isApiError } from '@pocketwise/api-client';
import type { BankConnection, BankStatus } from '@pocketwise/types';
import { bankConsentSchema } from '@pocketwise/validation';
import { FlaskConical, Info, Lock, ShieldCheck } from 'lucide-react';
import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useInvalidateFinance } from '@/lib/queries';
import { openPlaidLink } from './plaid-link';

type Step = 'consent' | 'working' | 'bank' | 'saving' | 'mock';

/**
 * Connecting (or, with {@code reconnect}, repairing) a bank. A new connection always starts with explicit
 * consent. With a real provider the provider's own sign-in window opens: Pocketwise never sees the bank
 * password. The development mock bank is labelled as test data at every step.
 */
export function ConnectBankDialog({
  open,
  onOpenChange,
  status,
  reconnect,
  onConnected,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  status: BankStatus;
  reconnect?: BankConnection;
  onConnected?: (connection: BankConnection) => void;
}) {
  if (!open) return null;
  return (
    <ConnectFlow
      status={status}
      reconnect={reconnect}
      onOpenChange={onOpenChange}
      onDone={(c) => {
        onConnected?.(c);
        onOpenChange(false);
      }}
    />
  );
}

function ConnectFlow({
  status,
  reconnect,
  onOpenChange,
  onDone,
}: {
  status: BankStatus;
  reconnect?: BankConnection;
  onOpenChange: (open: boolean) => void;
  onDone: (connection: BankConnection) => void;
}) {
  const invalidate = useInvalidateFinance();
  const [step, setStep] = useState<Step>(reconnect ? (status.mock ? 'mock' : 'consent') : 'consent');
  const [consent, setConsent] = useState(false);
  const [consentError, setConsentError] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function finish(connection: BankConnection) {
    await invalidate();
    onDone(connection);
  }

  async function start() {
    setError(null);
    if (!reconnect) {
      const parsed = bankConsentSchema.safeParse({ consent });
      if (!parsed.success) {
        setConsentError(parsed.error.issues[0]?.message ?? 'Please agree to continue');
        return;
      }
    }
    setConsentError(null);
    setStep('working');
    try {
      const link = await api.bank.linkToken(reconnect?.id);
      if (link.mock) {
        setStep('mock');
        return;
      }
      setStep('bank');
      const publicToken = await openPlaidLink(link.linkToken);
      if (!publicToken) {
        setStep('consent');
        return;
      }
      setStep('saving');
      await finish(
        reconnect
          ? await api.bank.reconnected(reconnect.id)
          : await api.bank.connect({ publicToken, consent: true }),
      );
    } catch (e) {
      setError(isApiError(e) || !(e instanceof Error) ? applyApiError(e) : e.message);
      setStep('consent');
    }
  }

  async function signInToMock() {
    setBusy(true);
    setError(null);
    try {
      await finish(
        reconnect
          ? await api.bank.reconnected(reconnect.id)
          : await api.bank.connect({ publicToken: `mock-public-${crypto.randomUUID()}`, consent: true }),
      );
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  }

  // Our dialog blocks clicks and keeps focus everywhere else on the page, so it steps aside while the provider's own
  // window is open. This component stays mounted and brings it back afterwards.
  return (
    <Dialog open={step !== 'bank'} onOpenChange={onOpenChange}>
      <DialogContent
        title={reconnect ? `Reconnect ${reconnect.institutionName}` : 'Connect a bank'}
        description={reconnect ? 'Sign in to your bank again to resume syncing.' : 'Optional. Manual tracking keeps working either way.'}
        className="max-w-lg"
      >
        {step === 'mock' ? mockBank() : step === 'saving' ? <Spinner label="Adding your accounts" /> : consentForm()}
      </DialogContent>
    </Dialog>
  );

  function mockBank() {
    return (
      <div className="flex flex-col gap-4">
        <Alert title="Development mock bank: test data only">
          This isn’t a real bank and no real accounts are involved. It exists so the app can be tried without real
          bank credentials.
        </Alert>
        {error && <Alert tone="error">{error}</Alert>}
        <div className="rounded-lg border border-dashed border-border p-4">
          <p className="flex items-center gap-2 font-medium">
            <FlaskConical className="h-5 w-5 text-primary" aria-hidden /> {status.providerLabel ?? 'Development Mock Bank'}
          </p>
          <p className="mt-1 text-sm text-text-secondary">
            {reconnect
              ? 'Pretend to sign in again. Syncing resumes straight away.'
              : 'Adds “Mock Chequing” and “Mock Visa” with about six weeks of sample transactions.'}
          </p>
          <Button className="mt-4 w-full" loading={busy} onClick={signInToMock}>
            {reconnect ? 'Sign in to the mock bank again' : 'Sign in to the mock bank'}
          </Button>
        </div>
      </div>
    );
  }

  function consentForm() {
    return (
    <div className="flex flex-col gap-4">
      {error && <Alert tone="error">{error}</Alert>}
      {!reconnect && (
        <>
          <ul className="flex flex-col gap-3 text-sm">
            <li className="flex gap-3">
              <ShieldCheck className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
              <span>
                <strong className="font-medium">Read-only.</strong> We can see account names, balances and
                transactions. We can’t move money.
              </span>
            </li>
            <li className="flex gap-3">
              <Lock className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
              <span>
                <strong className="font-medium">We never see your bank password.</strong> You sign in through{' '}
                {status.mock ? 'the development mock bank' : `${status.providerLabel ?? 'our connection provider'}, a separate company`}, and
                we keep only an encrypted access key that you can revoke at any time.
              </span>
            </li>
            <li className="flex gap-3">
              <ShieldCheck className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
              <span>
                <strong className="font-medium">Private by default.</strong> Imported transactions are only visible to
                you unless you choose to share one with your household.
              </span>
            </li>
            {!status.mock && (
              <li className="flex gap-3">
                <Info className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
                <span>
                  <strong className="font-medium">Check your bank’s rules.</strong> Some banks’ agreements limit entering
                  your sign-in details anywhere but the bank itself, which can affect their fraud protection.
                </span>
              </li>
            )}
          </ul>
          <Checkbox
            label="I agree to share read-only data from my bank accounts with Pocketwise"
            hint="You can disconnect whenever you like, and choose whether to keep what was imported."
            checked={consent}
            onChange={(e) => setConsent(e.target.checked)}
            aria-invalid={consentError ? true : undefined}
          />
          {consentError && (
            <p className="text-sm text-danger-strong" role="alert">
              {consentError}
            </p>
          )}
        </>
      )}
      <Button onClick={start} loading={step === 'working'}>
        {reconnect ? 'Sign in again' : 'Continue to your bank'}
      </Button>
    </div>
    );
  }
}
