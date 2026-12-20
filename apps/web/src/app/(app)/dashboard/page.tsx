'use client';

import { CalendarClock, Landmark, Receipt, Wallet } from 'lucide-react';
import Link from 'next/link';
import { VerifyEmailBanner } from '@/components/layout/verify-email-banner';
import { Badge } from '@/components/ui/badge';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { useAuth } from '@/lib/auth-context';
import { greeting } from '@/lib/utils';

/**
 * Milestone 1 dashboard. Financial figures appear only once real data exists (Phase 2);
 * we never show sample numbers.
 */
const upcoming = [
  {
    icon: Landmark,
    title: 'Bank balance',
    body: 'What your included accounts actually hold. Added manually or, if you choose, from a connected bank.',
  },
  {
    icon: Wallet,
    title: 'Income',
    body: 'Confirmed income is money that arrived. Expected paydays are shown separately and never counted early.',
  },
  {
    icon: Receipt,
    title: 'Upcoming bills',
    body: 'What needs to be paid next, and who in your household is responsible.',
  },
  {
    icon: CalendarClock,
    title: 'Available to spend',
    body: 'An estimate: balance minus bills due before your next payday. We always show how it was calculated.',
  },
];

export default function DashboardPage() {
  const { user } = useAuth();
  if (!user) return null;
  const firstName = user.displayName.split(' ')[0];

  return (
    <>
      <div className="mb-6">
        <h1 className="text-2xl sm:text-3xl">{greeting(user.timezone)}, {firstName}</h1>
        <p className="mt-1 text-text-secondary">Here&apos;s where things stand.</p>
      </div>

      {!user.emailVerified && <VerifyEmailBanner email={user.email} />}

      <Card className="mb-6">
        <CardHeader>
          <div className="flex flex-wrap items-center gap-2">
            <CardTitle>Your dashboard is ready for your numbers</CardTitle>
            <Badge>Coming in the next release</Badge>
          </div>
          <CardDescription>
            Income, bills and expenses arrive in the next Pocketwise release. Until then there&apos;s nothing to
            calculate — and we&apos;d rather show nothing than show a guess.
          </CardDescription>
        </CardHeader>
        <p className="text-sm text-text-secondary">
          Amounts will be shown in <strong>{user.defaultCurrency}</strong> and dates in your timezone ({user.timezone.replace(/_/g, ' ')}).{' '}
          <Link href="/settings" className="text-primary underline-offset-4 hover:underline">Change preferences</Link>
        </p>
      </Card>

      <section aria-labelledby="what-youll-see">
        <h2 id="what-youll-see" className="mb-3 text-lg">What you&apos;ll see here</h2>
        <ul className="grid gap-4 sm:grid-cols-2">
          {upcoming.map(({ icon: Icon, title, body }) => (
            <li key={title}>
              <Card className="h-full">
                <div className="flex items-start gap-3">
                  <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full bg-primary-light text-primary">
                    <Icon className="h-5 w-5" aria-hidden />
                  </span>
                  <div>
                    <h3 className="font-semibold">{title}</h3>
                    <p className="mt-1 text-sm text-text-secondary">{body}</p>
                  </div>
                </div>
              </Card>
            </li>
          ))}
        </ul>
      </section>
    </>
  );
}
