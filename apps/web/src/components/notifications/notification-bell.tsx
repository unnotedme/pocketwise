'use client';

import { Bell } from 'lucide-react';
import Link from 'next/link';
import { useUnreadCount } from '@/lib/notifications';
import { cn } from '@/lib/utils';

/** Link to the notification list with the unread count in its accessible name. */
export function NotificationBell({ className, onNavigate }: { className?: string; onNavigate?: () => void }) {
  const { data: unread = 0 } = useUnreadCount();
  const label = unread === 0 ? 'Notifications' : `Notifications, ${unread} unread`;
  return (
    <Link
      href="/notifications"
      onClick={onNavigate}
      aria-label={label}
      className={cn(
        'relative inline-flex h-8 w-8 items-center justify-center rounded-sm text-text-secondary hover:bg-text-primary/5 hover:text-text-primary pointer-coarse:h-11 pointer-coarse:w-11',
        className,
      )}
    >
      <Bell className="h-4 w-4 pointer-coarse:h-5 pointer-coarse:w-5" strokeWidth={1.75} aria-hidden />
      {unread > 0 && (
        <span
          aria-hidden
          className="absolute -right-0.5 -top-0.5 min-w-4 rounded-full bg-primary px-1 text-center text-[0.6875rem] font-semibold leading-4 pointer-coarse:right-1 pointer-coarse:top-1 text-primary-foreground"
        >
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  );
}
