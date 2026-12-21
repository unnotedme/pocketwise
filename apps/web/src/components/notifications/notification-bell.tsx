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
        'relative inline-flex h-11 w-11 items-center justify-center rounded-md text-text-primary hover:bg-primary-light/60',
        className,
      )}
    >
      <Bell className="h-5 w-5" aria-hidden />
      {unread > 0 && (
        <span
          aria-hidden
          className="absolute right-1 top-1 min-w-5 rounded-full bg-primary px-1.5 text-center text-xs font-semibold leading-5 text-primary-foreground"
        >
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  );
}
