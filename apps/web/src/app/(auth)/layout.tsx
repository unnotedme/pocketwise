import Link from 'next/link';
import type { ReactNode } from 'react';
import { Logo } from '@/components/ui/logo';

export default function AuthLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <Link href="/" className="mb-8 rounded-md" aria-label="Pocketwise home">
        <Logo />
      </Link>
      <main id="main" className="w-full max-w-md rounded-xl border border-border bg-surface p-6 shadow-soft sm:p-8">
        {children}
      </main>
      <p className="mt-6 max-w-sm text-center text-xs text-text-secondary">
        Your money. Your household. Your plans. We never ask for your bank password.
      </p>
    </div>
  );
}
