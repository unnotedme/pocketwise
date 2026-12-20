'use client';

import { CalendarClock, Home, ShieldCheck, Wallet } from 'lucide-react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { Logo } from '@/components/ui/logo';
import { useAuth } from '@/lib/auth-context';

const questions = [
  { icon: Wallet, title: 'How much money do I have?', body: 'Bank balance, confirmed income and budgets — each clearly labelled.' },
  { icon: CalendarClock, title: 'What needs to be paid next?', body: 'Bills and paydays on one calm calendar, with gentle reminders.' },
  { icon: Home, title: 'How much can I safely spend?', body: 'An honest estimate that only counts money you actually have.' },
];

export default function HomePage() {
  const { status, user } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (status === 'authenticated' && user) router.replace(user.onboardingCompleted ? '/dashboard' : '/onboarding');
  }, [status, user, router]);

  return (
    <div className="min-h-dvh">
      <header className="mx-auto flex max-w-5xl items-center justify-between px-4 py-6">
        <Logo />
        <nav className="flex gap-2" aria-label="Account">
          <Button asChild variant="ghost"><Link href="/login">Sign in</Link></Button>
          <Button asChild><Link href="/register">Get started</Link></Button>
        </nav>
      </header>
      <main id="main" className="mx-auto max-w-5xl px-4 pb-20 pt-10">
        <section className="max-w-2xl">
          <p className="mb-3 inline-block rounded-full bg-primary-light px-3 py-1 text-sm font-medium text-primary">Made for Canadian households</p>
          <h1 className="text-4xl sm:text-5xl">Your money. Your household. Your plans.</h1>
          <p className="mt-4 text-lg text-text-secondary">
            Pocketwise helps you and the people you live with keep track of income, bills and spending — without
            spreadsheets, jargon or judgment.
          </p>
          <div className="mt-8 flex flex-wrap gap-3">
            <Button asChild size="lg"><Link href="/register">Create a free account</Link></Button>
            <Button asChild size="lg" variant="outline"><Link href="/login">I already have one</Link></Button>
          </div>
        </section>
        <section aria-labelledby="questions" className="mt-16">
          <h2 id="questions" className="sr-only">What Pocketwise answers</h2>
          <ul className="grid gap-4 sm:grid-cols-3">
            {questions.map(({ icon: Icon, title, body }) => (
              <li key={title} className="rounded-lg border border-border bg-surface p-6 shadow-soft">
                <Icon className="mb-3 h-6 w-6 text-primary" aria-hidden />
                <h3 className="text-base font-semibold">{title}</h3>
                <p className="mt-1 text-sm text-text-secondary">{body}</p>
              </li>
            ))}
          </ul>
        </section>
        <p className="mt-12 flex items-center gap-2 text-sm text-text-secondary">
          <ShieldCheck className="h-4 w-4 text-primary" aria-hidden />
          Connecting a bank is always optional. Private spending stays private, even inside a household.
        </p>
      </main>
    </div>
  );
}
