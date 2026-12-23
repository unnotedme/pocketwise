'use client';

import { relativeDayInSentence, type RecurringSuggestion } from '@pocketwise/types';
import { Plus, Repeat, X } from 'lucide-react';
import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Dialog, DialogContent } from '@/components/ui/dialog';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { money, useLocale, useToday } from '@/lib/format';
import { useInvalidateFinance, useRecurringSuggestions } from '@/lib/queries';
import { BillForm } from './bill-form';

const FREQUENCY_TEXT: Record<string, string> = {
  WEEKLY: 'every week',
  BIWEEKLY: 'every 2 weeks',
  MONTHLY: 'every month',
  QUARTERLY: 'every 3 months',
  ANNUALLY: 'every year',
};

const BILL_FREQUENCY = (f: string) =>
  (['WEEKLY', 'BIWEEKLY', 'MONTHLY', 'QUARTERLY', 'ANNUALLY'].includes(f) ? f : 'MONTHLY') as
    'WEEKLY' | 'BIWEEKLY' | 'MONTHLY' | 'QUARTERLY' | 'ANNUALLY';

/** Repeating charges in the person's spending that aren't set up as bills yet. Renders nothing when there are none. */
export function RecurringSuggestions() {
  const today = useToday();
  const locale = useLocale();
  const suggestions = useRecurringSuggestions();
  const invalidate = useInvalidateFinance();
  const [adding, setAdding] = useState<RecurringSuggestion | null>(null);
  const [dismissed, setDismissed] = useState<RecurringSuggestion | null>(null);
  const [error, setError] = useState<string | null>(null);

  const dismiss = async (s: RecurringSuggestion) => {
    setError(null);
    try {
      await api.recurring.dismiss(s.merchantKey);
      setDismissed(s);
      await invalidate();
    } catch (e) {
      setError(applyApiError(e));
    }
  };

  const restore = async (s: RecurringSuggestion) => {
    setError(null);
    try {
      await api.recurring.restore(s.merchantKey);
      setDismissed(null);
      await invalidate();
    } catch (e) {
      setError(applyApiError(e));
    }
  };

  const list = suggestions.data ?? [];
  if (list.length === 0 && !dismissed && !error) return null;

  return (
    <Card className="mb-6">
      <CardHeader>
        <CardTitle className="flex items-center gap-2"><Repeat className="h-5 w-5 text-primary" aria-hidden /> Looks like a regular bill</CardTitle>
        <CardDescription>
          These charges repeat in your spending. Adding them as bills means they’re set aside before payday.
        </CardDescription>
      </CardHeader>
      <div aria-live="polite">
        {error && <Alert tone="error" className="mb-3">{error}</Alert>}
        {dismissed && (
          <Alert className="mb-3">
            We won’t suggest {dismissed.name} again.{' '}
            <Button size="sm" variant="ghost" onClick={() => restore(dismissed)}>Undo</Button>
          </Alert>
        )}
      </div>
      <ul className="-mx-6 divide-y divide-border">
        {list.map((s) => (
          <li key={s.merchantKey} className="flex flex-col gap-2 px-6 py-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="min-w-0">
              <p className="font-medium">{s.name}</p>
              <p className="text-sm text-text-secondary">
                {s.amountVaries ? 'About ' : ''}{money(s.typicalAmount, s.currency)} {FREQUENCY_TEXT[s.frequency] ?? ''} · seen {s.count} times ·
                next likely {relativeDayInSentence(s.nextDate, today, locale)}
              </p>
            </div>
            <div className="flex shrink-0 flex-wrap gap-1">
              <Button size="sm" onClick={() => setAdding(s)}><Plus className="h-4 w-4" aria-hidden /> Add as bill</Button>
              <Button size="sm" variant="ghost" onClick={() => dismiss(s)} aria-label={`${s.name} is not a bill`}>
                <X className="h-4 w-4" aria-hidden /> Not a bill
              </Button>
            </div>
          </li>
        ))}
      </ul>
      <Dialog open={adding !== null} onOpenChange={(o) => !o && setAdding(null)}>
        {adding && (
          <DialogContent title={`Add ${adding.name} as a bill`} className="max-w-xl">
            <BillForm
              prefill={{
                name: adding.name,
                amount: adding.typicalAmount,
                categoryId: adding.categoryId,
                frequency: BILL_FREQUENCY(adding.frequency),
                startDate: adding.nextDate,
              }}
              onDone={() => setAdding(null)}
            />
          </DialogContent>
        )}
      </Dialog>
    </Card>
  );
}
