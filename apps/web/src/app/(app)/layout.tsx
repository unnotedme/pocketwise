'use client';

import { usePathname, useRouter } from 'next/navigation';
import { useEffect, type ReactNode } from 'react';
import { AppShell } from '@/components/layout/app-shell';
import { Spinner } from '@/components/ui/spinner';
import { useAuth } from '@/lib/auth-context';

/** Client-side guard for UX only — every API call is authorized by the server. */
export default function AppLayout({ children }: { children: ReactNode }) {
  const { status, user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();

  useEffect(() => {
    if (status === 'anonymous') router.replace(`/login?next=${encodeURIComponent(pathname)}`);
    else if (status === 'authenticated' && user && !user.onboardingCompleted) router.replace('/onboarding');
  }, [status, user, router, pathname]);

  if (status !== 'authenticated' || !user?.onboardingCompleted) {
    return (
      <div className="flex min-h-dvh items-center justify-center">
        <Spinner label="Loading your workspace" />
      </div>
    );
  }
  return <AppShell>{children}</AppShell>;
}
