'use client';

import { formatDate, type SettleUp, type SuggestedPayment } from '@pocketwise/types';
import { HandCoins, Trash2 } from 'lucide-react';
import { useState, type FormEvent } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money, useLocale, useToday } from '@/lib/format';
import { useInvalidateFinance, useSettleUp } from '@/lib/queries';

/**
 * Who owes whom for shared spending: each shared purchase is split equally between the people in the household at
 * the time. Members record the payments they make to each other to settle up.
 */
export function SettleUpCard({ me }: { me: string }) {
  const locale = useLocale();
  const settle = useSettleUp(true);
  const invalidate = useInvalidateFinance();
  const [recording, setRecording] = useState<SuggestedPayment | 'custom' | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const s = settle.data;
  const m = (v: string) => money(v, s?.currency ?? 'CAD', locale);
  const name = (id: string, n: string) => (id === me ? 'You' : n);

  const remove = async (id: string) => {
    setError(null);
    try {
      await api.household.removeSettlement(id);
      setNotice('Payment removed.');
      await invalidate();
    } catch (e) {
      setError(applyApiError(e));
    }
  };

  return (
    <Card flat>
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><HandCoins className="h-5 w-5 text-primary" aria-hidden /> Who owes whom</CardTitle>
        <CardDescription>
          Shared purchases are split equally between everyone in the household at the time. Private spending isn’t counted.
        </CardDescription>
      </CardHeader>
      {settle.error && <Alert tone="error">We couldn’t load shared balances. Please try again.</Alert>}
      {settle.isLoading && <Spinner label="Loading shared balances" />}
      <div aria-live="polite">
        {error && <Alert tone="error" className="mb-3">{error}</Alert>}
        {notice && <Alert tone="success" className="mb-3">{notice}</Alert>}
      </div>
      {s && (
        <div className="flex flex-col gap-4">
          {s.sharedTransactionCount === 0 ? (
            <p className="text-sm text-text-secondary">No shared spending yet. Tick “Share this transaction” when you add one and it’s split here.</p>
          ) : s.suggested.length === 0 ? (
            <p className="font-medium">You’re all square.</p>
          ) : (
            <ul className="flex flex-col gap-2">
              {s.suggested.map((p) => (
                <li key={`${p.fromUserId}-${p.toUserId}`} className="flex flex-col gap-2 rounded-md border border-border p-3 sm:flex-row sm:items-center sm:justify-between">
                  <p>
                    <span className="font-medium">{name(p.fromUserId, p.fromName)}</span> {p.fromUserId === me ? 'owe' : 'owes'}{' '}
                    <span className="font-medium">{p.toUserId === me ? 'you' : p.toName}</span>{' '}
                    <span className="font-semibold tabular-nums">{m(p.amount)}</span>
                  </p>
                  {(p.fromUserId === me || p.toUserId === me) && (
                    <Button size="sm" variant="secondary" onClick={() => { setRecording(p); setNotice(null); }}>Record payment</Button>
                  )}
                </li>
              ))}
            </ul>
          )}

          {s.members.length > 0 && s.sharedTransactionCount > 0 && (
            <div className="overflow-x-auto">
              <table className="w-full min-w-[420px] text-sm">
                <caption className="sr-only">Shared spending by member</caption>
                <thead className="text-left text-text-secondary">
                  <tr className="border-b border-border">
                    <th scope="col" className="py-2 pr-3 font-medium">Member</th>
                    <th scope="col" className="py-2 pr-3 text-right font-medium">Paid</th>
                    <th scope="col" className="py-2 pr-3 text-right font-medium">Their share</th>
                    <th scope="col" className="py-2 text-right font-medium">Balance</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {s.members.map((b) => (
                    <tr key={b.userId}>
                      <th scope="row" className="py-2 pr-3 text-left font-normal">{name(b.userId, b.name)}{!b.currentMember && ' (former member)'}</th>
                      <td className="py-2 pr-3 text-right tabular-nums">{m(b.paid)}</td>
                      <td className="py-2 pr-3 text-right tabular-nums">{m(b.share)}</td>
                      <td className="py-2 text-right tabular-nums">
                        {Number(b.net) === 0 ? 'Square' : Number(b.net) > 0 ? `Is owed ${m(b.net)}` : `Owes ${m(b.net.replace('-', ''))}`}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {recording ? (
            <SettlementForm s={s} me={me} suggestion={recording === 'custom' ? null : recording}
              onDone={(msg) => { setRecording(null); setNotice(msg); }} onCancel={() => setRecording(null)} />
          ) : (
            s.members.length > 1 && (
              <div><Button size="sm" variant="ghost" onClick={() => { setRecording('custom'); setNotice(null); }}>Record a different payment</Button></div>
            )
          )}

          {s.recentSettlements.length > 0 && (
            <section aria-labelledby="settle-history">
              <h3 id="settle-history" className="mb-2 font-semibold">Recorded payments</h3>
              <ul className="divide-y divide-border text-sm">
                {s.recentSettlements.map((p) => (
                  <li key={p.id} className="flex items-center justify-between gap-2 py-2">
                    <span className="min-w-0">
                      {formatDate(p.settledOn, locale)} · {name(p.fromUserId, p.fromName)} paid {p.toUserId === me ? 'you' : p.toName}{' '}
                      <span className="tabular-nums">{money(p.amount, p.currency, locale)}</span>
                      {p.note && <span className="text-text-secondary"> · {p.note}</span>}
                    </span>
                    {p.canDelete && (
                      <Button size="sm" variant="ghost" onClick={() => remove(p.id)} aria-label={`Remove the ${money(p.amount, p.currency, locale)} payment on ${formatDate(p.settledOn, locale)}`}>
                        <Trash2 className="h-4 w-4" aria-hidden />
                      </Button>
                    )}
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>
      )}
    </Card>
  );
}

function SettlementForm({ s, me, suggestion, onDone, onCancel }: {
  s: SettleUp; me: string; suggestion: SuggestedPayment | null; onDone: (message: string) => void; onCancel: () => void;
}) {
  const today = useToday();
  const locale = useLocale();
  const invalidate = useInvalidateFinance();
  const others = s.members.filter((b) => b.userId !== me);
  const [direction, setDirection] = useState<'paid' | 'received'>(suggestion && suggestion.toUserId === me ? 'received' : 'paid');
  const [other, setOther] = useState(suggestion ? (suggestion.fromUserId === me ? suggestion.toUserId : suggestion.fromUserId) : (others[0]?.userId ?? ''));
  const [amount, setAmount] = useState(suggestion?.amount ?? '');
  const [date, setDate] = useState(today);
  const [note, setNote] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const clean = amount.replace(/[$,\s]/g, '');
    if (!/^\d+(\.\d{1,2})?$/.test(clean) || Number(clean) <= 0) {
      setError('Enter an amount like 40 or 39.50.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      const saved = await api.household.recordSettlement({
        fromUserId: direction === 'paid' ? me : other,
        toUserId: direction === 'paid' ? other : me,
        amount: clean,
        settledOn: date,
        note: note.trim() || null,
      });
      await invalidate();
      onDone(`Recorded: ${saved.fromUserId === me ? 'you' : saved.fromName} paid ${saved.toUserId === me ? 'you' : saved.toName} ${money(saved.amount, saved.currency, locale)}.`);
    } catch (err) {
      setError(applyApiError(err));
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="grid gap-4 rounded-md border border-border p-4 sm:grid-cols-2">
      {error && <Alert tone="error" className="sm:col-span-2">{error}</Alert>}
      <Field label="I">
        <Select value={direction} onChange={(e) => setDirection(e.target.value as 'paid' | 'received')}>
          <option value="paid">paid</option>
          <option value="received">received money from</option>
        </Select>
      </Field>
      <Field label="Who">
        <Select value={other} onChange={(e) => setOther(e.target.value)}>
          {others.map((b) => <option key={b.userId} value={b.userId}>{b.name}</option>)}
        </Select>
      </Field>
      <Field label="Amount"><Input inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} /></Field>
      <Field label="Date"><Input type="date" max={today} value={date} onChange={(e) => setDate(e.target.value || today)} /></Field>
      <div className="sm:col-span-2">
        <Field label="Note (optional)" hint="Pocketwise only records this; it doesn’t move any money.">
          <Input value={note} maxLength={200} onChange={(e) => setNote(e.target.value)} placeholder="e-Transfer" />
        </Field>
      </div>
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button type="submit" loading={busy}>Record payment</Button>
        <Button type="button" variant="ghost" onClick={onCancel}>Cancel</Button>
      </div>
    </form>
  );
}
