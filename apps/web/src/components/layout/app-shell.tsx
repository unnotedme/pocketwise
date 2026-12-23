'use client';

import { LogOut, Menu, X } from 'lucide-react';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useState, type ReactNode } from 'react';
import { QuickAddButton } from '@/components/finance/quick-add';
import { NotificationBell } from '@/components/notifications/notification-bell';
import { Logo } from '@/components/ui/logo';
import { useAuth } from '@/lib/auth-context';
import { NAV_ITEMS } from '@/lib/nav';
import { cn } from '@/lib/utils';

function NavLinks({ onNavigate }: { onNavigate?: () => void }) {
  const pathname = usePathname();
  return (
    <ul className="flex flex-col gap-1">
      {NAV_ITEMS.map(({ href, label, icon: Icon, phase }) => {
        const active = pathname === href || pathname.startsWith(`${href}/`);
        return (
          <li key={href}>
            <Link
              href={href}
              onClick={onNavigate}
              aria-current={active ? 'page' : undefined}
              className={cn(
                'flex min-h-11 items-center gap-3 rounded-md px-3 text-sm font-medium transition-colors',
                active ? 'bg-primary text-primary-foreground' : 'text-text-primary hover:bg-primary-light/60',
              )}
            >
              <Icon className="h-5 w-5 shrink-0" aria-hidden />
              <span className="flex-1">{label}</span>
              {phase && (
                <span className={cn('text-xs', active ? 'text-primary-foreground/80' : 'text-text-secondary')}>Soon</span>
              )}
            </Link>
          </li>
        );
      })}
    </ul>
  );
}

function UserBlock() {
  const { user, logout } = useAuth();
  if (!user) return null;
  const initials = user.displayName.split(/\s+/).map((p) => p[0]).join('').slice(0, 2).toUpperCase();
  return (
    <div className="flex items-center gap-3 border-t border-border pt-4">
      <span aria-hidden className="flex h-10 w-10 items-center justify-center rounded-full bg-accent/20 font-semibold text-text-primary">{initials}</span>
      <div className="min-w-0 flex-1">
        <p className="truncate text-sm font-medium">{user.displayName}</p>
        <p className="truncate text-xs text-text-secondary">{user.email}</p>
      </div>
      <button
        type="button"
        onClick={() => void logout()}
        className="inline-flex h-11 w-11 items-center justify-center rounded-md text-text-secondary hover:bg-primary-light/60"
        aria-label="Sign out"
      >
        <LogOut className="h-5 w-5" aria-hidden />
      </button>
    </div>
  );
}

export function AppShell({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false);

  return (
    <div className="min-h-dvh lg:grid lg:grid-cols-[260px_minmax(0,1fr)]">
      <aside className="hidden border-r border-border bg-surface/70 px-4 py-6 lg:flex lg:flex-col lg:gap-6" aria-label="Main">
        <div className="flex items-center justify-between px-2">
          <Link href="/dashboard"><Logo /></Link>
          <NotificationBell />
        </div>
        <QuickAddButton className="w-full" />
        <nav aria-label="Primary" className="flex-1"><NavLinks /></nav>
        <UserBlock />
      </aside>

      <header className="sticky top-0 z-30 flex items-center justify-between border-b border-border bg-background/95 px-4 py-3 backdrop-blur lg:hidden">
        <Link href="/dashboard" onClick={() => setOpen(false)}><Logo /></Link>
        <div className="flex items-center gap-2">
        <NotificationBell onNavigate={() => setOpen(false)} />
        <QuickAddButton />
        <button
          type="button"
          onClick={() => setOpen((o) => !o)}
          aria-expanded={open}
          aria-controls="mobile-nav"
          aria-label={open ? 'Close menu' : 'Open menu'}
          className="inline-flex h-11 w-11 items-center justify-center rounded-md hover:bg-primary-light/60"
        >
          {open ? <X className="h-6 w-6" aria-hidden /> : <Menu className="h-6 w-6" aria-hidden />}
        </button>
        </div>
      </header>
      {open && (
        <div id="mobile-nav" className="fixed inset-x-0 top-[65px] bottom-0 z-20 flex flex-col gap-6 overflow-y-auto bg-background px-4 py-4 lg:hidden">
          <nav aria-label="Primary"><NavLinks onNavigate={() => setOpen(false)} /></nav>
          <UserBlock />
        </div>
      )}

      <main id="main" className="mx-auto w-full max-w-5xl px-4 py-8 sm:px-8">{children}</main>
    </div>
  );
}
