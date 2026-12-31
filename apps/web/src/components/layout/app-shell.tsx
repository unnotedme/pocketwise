'use client';

import { LogOut, Menu, X } from 'lucide-react';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { useId, useState, type ReactNode } from 'react';
import { QuickAddButton } from '@/components/finance/quick-add';
import { NotificationBell } from '@/components/notifications/notification-bell';
import { Logo } from '@/components/ui/logo';
import { useAuth } from '@/lib/auth-context';
import { NAV_GROUPS } from '@/lib/nav';
import { cn } from '@/lib/utils';

function NavLinks({ onNavigate }: { onNavigate?: () => void }) {
  const pathname = usePathname();
  const id = useId();
  return (
    <div className="flex flex-col gap-4">
      {NAV_GROUPS.map((group, i) => (
        <div key={group.label ?? 'top'}>
          {group.label && (
            <p id={`${id}-${i}`} className="px-2 pb-1 text-xs font-medium text-text-secondary">{group.label}</p>
          )}
          <ul className="flex flex-col gap-px" aria-labelledby={group.label ? `${id}-${i}` : undefined}>
            {group.items.map(({ href, label, icon: Icon, phase }) => {
              const active = pathname === href || pathname.startsWith(`${href}/`);
              return (
                <li key={href}>
                  <Link
                    href={href}
                    onClick={onNavigate}
                    aria-current={active ? 'page' : undefined}
                    className={cn(
                      'flex min-h-8 items-center gap-2.5 rounded-sm px-2 text-sm transition-colors pointer-coarse:min-h-11',
                      active
                        ? 'bg-text-primary/[0.07] font-medium text-text-primary'
                        : 'text-text-secondary hover:bg-text-primary/[0.04] hover:text-text-primary',
                    )}
                  >
                    <Icon className={cn('h-4 w-4 shrink-0', active && 'text-primary')} strokeWidth={1.75} aria-hidden />
                    <span className="flex-1">{label}</span>
                    {phase && <span className="text-xs text-text-secondary">Soon</span>}
                  </Link>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </div>
  );
}

function UserBlock() {
  const { user, logout } = useAuth();
  if (!user) return null;
  const initials = user.displayName.split(/\s+/).map((p) => p[0]).join('').slice(0, 2).toUpperCase();
  return (
    <div className="flex items-center gap-2.5 px-2">
      <span aria-hidden className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-primary-light text-xs font-semibold text-primary">{initials}</span>
      <div className="min-w-0 flex-1 leading-tight">
        <p className="truncate text-sm font-medium">{user.displayName}</p>
        <p className="truncate text-xs text-text-secondary">{user.email}</p>
      </div>
      <button
        type="button"
        onClick={() => void logout()}
        className="inline-flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-sm text-text-secondary hover:bg-text-primary/5 hover:text-text-primary pointer-coarse:h-11 pointer-coarse:w-11"
        aria-label="Sign out"
      >
        <LogOut className="h-4 w-4" aria-hidden />
      </button>
    </div>
  );
}

export function AppShell({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false);

  return (
    <div className="min-h-dvh bg-surface lg:grid lg:grid-cols-[240px_minmax(0,1fr)]">
      <aside className="sticky top-0 hidden h-dvh flex-col border-r border-border bg-background lg:flex" aria-label="Main">
        <div className="flex items-center justify-between px-4 pb-2 pt-4">
          <Link href="/dashboard" className="flex rounded-sm"><Logo /></Link>
          <NotificationBell />
        </div>
        <div className="flex-1 overflow-y-auto px-2 pb-4">
          <QuickAddButton appearance="row" className="mb-3" />
          <nav aria-label="Primary"><NavLinks /></nav>
        </div>
        <div className="border-t border-border py-3"><UserBlock /></div>
      </aside>

      <header className="sticky top-0 z-30 flex h-14 items-center justify-between border-b border-border bg-surface/95 px-4 backdrop-blur lg:hidden">
        <Link href="/dashboard" className="flex rounded-sm" onClick={() => setOpen(false)}><Logo /></Link>
        <div className="flex items-center gap-1">
          <NotificationBell onNavigate={() => setOpen(false)} />
          <QuickAddButton />
          <button
            type="button"
            onClick={() => setOpen((o) => !o)}
            aria-expanded={open}
            aria-controls="mobile-nav"
            aria-label={open ? 'Close menu' : 'Open menu'}
            className="-mr-2 inline-flex h-11 w-11 items-center justify-center rounded-md hover:bg-text-primary/5"
          >
            {open ? <X className="h-5 w-5" aria-hidden /> : <Menu className="h-5 w-5" aria-hidden />}
          </button>
        </div>
      </header>
      {open && (
        <div id="mobile-nav" className="fixed inset-x-0 bottom-0 top-14 z-20 flex flex-col gap-6 overflow-y-auto bg-surface px-2 py-4 lg:hidden">
          <nav aria-label="Primary"><NavLinks onNavigate={() => setOpen(false)} /></nav>
          <div className="border-t border-border pt-4"><UserBlock /></div>
        </div>
      )}

      <main id="main" className="mx-auto w-full max-w-5xl px-4 pb-20 pt-8 sm:px-8 lg:px-12 lg:pt-12">{children}</main>
    </div>
  );
}
