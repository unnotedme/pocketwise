'use client';

import { relativeDayInSentence } from '@pocketwise/types';
import { ArrowRight } from 'lucide-react';
import Link from 'next/link';
import { Card, CardHeader, CardTitle } from '@/components/ui/card';
import { money, useLocale, useToday } from '@/lib/format';
import { useForecast } from '@/lib/queries';

/** Dashboard summary of the forecast: the lowest point coming up, with links to the full view and the afford check. */
export function ForecastCard() {
  const today = useToday();
  const locale = useLocale();
  const { data: f } = useForecast(60, true);
  if (!f?.available || !f.lowestBalance || !f.lowestDate) return null;
  const m = (v: string) => money(v, f.currency, locale);
  const beforePayday = f.lowestBeforePayday && f.lowestBeforePaydayDate;
  return (
    <Card className="border-transparent bg-background">
      <CardHeader className="mb-2 flex-row items-center justify-between">
        <CardTitle>Plan ahead</CardTitle>
        <Link href="/forecast" className="inline-flex min-h-6 items-center gap-1 text-sm text-text-secondary hover:text-text-primary pointer-coarse:min-h-11">Forecast <ArrowRight className="h-3.5 w-3.5" aria-hidden /></Link>
      </CardHeader>
      <p>
        {beforePayday
          ? <>Before payday your balance is lowest {relativeDayInSentence(f.lowestBeforePaydayDate!, today, locale)}, at <span className="font-semibold tabular-nums">{m(f.lowestBeforePayday!)}</span>.</>
          : <>Over the next 60 days your balance is lowest {relativeDayInSentence(f.lowestDate, today, locale)}, at <span className="font-semibold tabular-nums">{m(f.lowestBalance)}</span>.</>}
      </p>
      {f.firstBelowZero && (
        <p className="mt-1 text-sm text-text-secondary">It could go below $0 around {relativeDayInSentence(f.firstBelowZero, today, locale)} — the forecast shows what’s behind it.</p>
      )}
      <Link href="/forecast#afford" className="mt-2 inline-flex min-h-8 items-center gap-1 text-sm font-medium text-primary pointer-coarse:min-h-11">
        Can I afford something? <ArrowRight className="h-3.5 w-3.5" aria-hidden />
      </Link>
    </Card>
  );
}
