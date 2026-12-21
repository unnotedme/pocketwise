'use client';

import type { BudgetingMode, User } from '@pocketwise/types';
import { displayNameSchema } from '@pocketwise/validation';
import { ArrowLeft, Home, User as UserIcon } from 'lucide-react';
import { useRouter } from 'next/navigation';
import { useEffect, useState } from 'react';
import { money } from '@/lib/format';
import { ConnectBankButton } from '@/components/bank/bank-connections';
import { AccountForm } from '@/components/finance/account-form';
import { BillForm } from '@/components/finance/bill-form';
import { IncomeForm } from '@/components/finance/income-form';
import { CurrencySelect, TimezoneSelect } from '@/components/settings/preference-fields';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Logo } from '@/components/ui/logo';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { applyApiError } from '@/lib/form-errors';
import { cn } from '@/lib/utils';

const STEPS = ['Welcome', 'Profile', 'Currency', 'Timezone', 'Budgeting style', 'Account', 'Income', 'Bills'] as const;

export default function OnboardingPage() {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === 'anonymous') router.replace('/login?next=/onboarding');
  }, [status, router]);

  if (status !== 'authenticated' || !user) {
    return <div className="flex min-h-dvh items-center justify-center"><Spinner /></div>;
  }
  return <OnboardingWizard user={user} />;
}

function OnboardingWizard({ user }: { user: User }) {
  const { setUser } = useAuth();
  const router = useRouter();
  const [step, setStep] = useState(0);
  const [displayName, setDisplayName] = useState(user.displayName);
  const [currency, setCurrency] = useState(user.defaultCurrency);
  const [timezone, setTimezone] = useState(user.timezone);
  const [mode, setMode] = useState<BudgetingMode>(user.budgetingMode);
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const next = () => { setError(null); setStep((s) => s + 1); };
  const back = () => { setError(null); setStep((s) => Math.max(0, s - 1)); };

  const [added, setAdded] = useState<{ account?: string; income?: string; bills: string[] }>({ bills: [] });

  /** Saves preferences before the money steps, so new accounts default to the chosen currency. */
  async function savePreferences() {
    setSaving(true);
    setError(null);
    try {
      setUser(await api.users.update({ displayName, defaultCurrency: currency, timezone, budgetingMode: mode }));
      setSaving(false);
      next();
    } catch (e) {
      setError(applyApiError(e));
      setSaving(false);
    }
  }

  async function finish() {
    setSaving(true);
    setError(null);
    try {
      setUser(await api.users.completeOnboarding());
      router.replace('/dashboard');
    } catch (e) {
      setError(applyApiError(e));
      setSaving(false);
    }
  }

  const nameError = step === 1 ? displayNameSchema.safeParse(displayName).error?.issues[0]?.message : undefined;

  return (
    <div className="flex min-h-dvh flex-col items-center px-4 py-10">
      <Logo className="mb-8" />
      <main id="main" className="w-full max-w-lg rounded-xl border border-border bg-surface p-6 shadow-soft sm:p-8">
        <p className="text-sm text-text-secondary" aria-live="polite">Step {step + 1} of {STEPS.length} · {STEPS[step]}</p>
        <div className="mb-6 mt-2 flex gap-1.5" aria-hidden>
          {STEPS.map((s, i) => (
            <span key={s} className={cn('h-1.5 flex-1 rounded-full', i <= step ? 'bg-primary' : 'bg-primary-light')} />
          ))}
        </div>

        {error && <Alert tone="error" className="mb-4">{error}</Alert>}

        {step === 0 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">Welcome to Pocketwise, {user.displayName}!</h1>
            <p className="text-text-secondary">
              Let&apos;s set up a few basics so your numbers make sense. This takes less than a minute, and you can change
              everything later in Settings.
            </p>
            <Button size="lg" onClick={next}>Let&apos;s go</Button>
          </section>
        )}

        {step === 1 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">What should we call you?</h1>
            <Field label="Display name" error={nameError} hint="Shown to household members you invite.">
              <Input value={displayName} onChange={(e) => setDisplayName(e.target.value)} autoComplete="given-name" />
            </Field>
            <StepNav onBack={back} onNext={next} nextDisabled={Boolean(nameError)} />
          </section>
        )}

        {step === 2 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">Which currency do you use most?</h1>
            <Field label="Default currency" hint="New expenses and budgets will use this currency.">
              <CurrencySelect value={currency} onChange={(e) => setCurrency(e.target.value)} />
            </Field>
            <StepNav onBack={back} onNext={next} />
          </section>
        )}

        {step === 3 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">Where are you based?</h1>
            <Field label="Timezone" hint="Used for due dates, paydays and reminders, so 'today' means your today.">
              <TimezoneSelect value={timezone} onChange={(e) => setTimezone(e.target.value)} />
            </Field>
            <StepNav onBack={back} onNext={next} />
          </section>
        )}

        {step === 4 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">How will you use Pocketwise?</h1>
            <fieldset className="flex flex-col gap-3">
              <legend className="sr-only">Budgeting style</legend>
              {([
                { value: 'PERSONAL', icon: UserIcon, title: 'Just me', body: 'Track your own income, bills and spending.' },
                { value: 'PERSONAL_AND_HOUSEHOLD', icon: Home, title: 'Me and my household', body: 'Also share some bills and budgets with a partner or family. Your private spending stays private.' },
              ] as const).map((o) => (
                <label
                  key={o.value}
                  className={cn(
                    'flex cursor-pointer gap-3 rounded-lg border p-4 transition-colors has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-focus-ring',
                    mode === o.value ? 'border-primary bg-primary-light/40' : 'border-border hover:bg-background',
                  )}
                >
                  <input type="radio" name="mode" value={o.value} checked={mode === o.value} onChange={() => setMode(o.value)} className="sr-only" />
                  <o.icon className="mt-0.5 h-5 w-5 shrink-0 text-primary" aria-hidden />
                  <span>
                    <span className="block font-medium">{o.title}</span>
                    <span className="block text-sm text-text-secondary">{o.body}</span>
                  </span>
                </label>
              ))}
            </fieldset>
            <div className="flex justify-between gap-3">
              <Button variant="ghost" onClick={back}><ArrowLeft className="h-4 w-4" aria-hidden />Back</Button>
              <Button onClick={savePreferences} loading={saving}>Continue</Button>
            </div>
          </section>
        )}

        {step === 5 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">Add your everyday account</h1>
            <p className="text-text-secondary">
              Enter today&apos;s balance from your banking app. If you&apos;d rather, you can connect a bank instead.
              That&apos;s optional, and you can do it any time from Accounts.
            </p>
            {added.account ? (
              <Alert tone="success">Added {added.account}. You can add more accounts later.</Alert>
            ) : (
              <>
                <ConnectBankButton
                  variant="secondary"
                  onConnected={(c) => {
                    setAdded((x) => ({ ...x, account: c.accounts.map((a) => a.name).join(' and ') || c.institutionName }));
                  }}
                />
                <AccountForm onDone={(a) => { setAdded((x) => ({ ...x, account: a.name })); next(); }} />
              </>
            )}
            <SkipNav onBack={back} onSkip={next} done={Boolean(added.account)} />
          </section>
        )}

        {step === 6 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">When do you get paid?</h1>
            <p className="text-text-secondary">We use your next payday to work out how long your money needs to last.</p>
            {added.income ? (
              <Alert tone="success">Added {added.income}.</Alert>
            ) : (
              <IncomeForm submitLabel="Save and continue" onDone={(src) => { setAdded((x) => ({ ...x, income: src.name })); next(); }} />
            )}
            <SkipNav onBack={back} onSkip={next} done={Boolean(added.income)} />
          </section>
        )}

        {step === 7 && (
          <section className="flex flex-col gap-4">
            <h1 className="text-2xl">Add your regular bills</h1>
            <p className="text-text-secondary">Rent, phone, insurance, subscriptions. Add as many as you like, or skip for now.</p>
            {added.bills.length > 0 && (
              <Alert tone="success">
                Added {added.bills.join(', ')}.
              </Alert>
            )}
            <BillForm compact submitLabel="Add bill" onDone={(b) => setAdded((x) => ({ ...x, bills: [...x.bills, `${b.name} (${money(b.amount, b.currency)})`] }))} />
            <div className="flex justify-between gap-3 border-t border-border pt-4">
              <Button variant="ghost" onClick={back}><ArrowLeft className="h-4 w-4" aria-hidden />Back</Button>
              <Button size="lg" onClick={finish} loading={saving}>
                {added.bills.length > 0 ? 'Go to my dashboard' : 'Skip and go to my dashboard'}
              </Button>
            </div>
          </section>
        )}
      </main>
    </div>
  );
}

function SkipNav({ onBack, onSkip, done }: { onBack: () => void; onSkip: () => void; done: boolean }) {
  return (
    <div className="flex justify-between gap-3 border-t border-border pt-4">
      <Button variant="ghost" onClick={onBack}><ArrowLeft className="h-4 w-4" aria-hidden />Back</Button>
      <Button variant={done ? 'primary' : 'ghost'} onClick={onSkip}>{done ? 'Continue' : 'Skip for now'}</Button>
    </div>
  );
}

function StepNav({ onBack, onNext, nextDisabled }: { onBack: () => void; onNext: () => void; nextDisabled?: boolean }) {
  return (
    <div className="flex justify-between gap-3">
      <Button variant="ghost" onClick={onBack}><ArrowLeft className="h-4 w-4" aria-hidden />Back</Button>
      <Button onClick={onNext} disabled={nextDisabled}>Continue</Button>
    </div>
  );
}
