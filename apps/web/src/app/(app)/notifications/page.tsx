'use client';

import { relativeTime, type AppNotification } from '@pocketwise/types';
import { Bell } from 'lucide-react';
import Link from 'next/link';
import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { EmptyState } from '@/components/ui/empty-state';
import { PageHeader } from '@/components/ui/page-header';
import { Segmented } from '@/components/ui/segmented';
import { Spinner } from '@/components/ui/spinner';
import { useMarkRead, useNotifications } from '@/lib/notifications';
import { cn } from '@/lib/utils';

function NotificationItem({ n, onOpen }: { n: AppNotification; onOpen: (n: AppNotification) => void }) {
  return (
    <li className={cn('flex gap-3 px-4 py-4 sm:px-6', !n.read && 'bg-primary-light/30')}>
      <span
        aria-hidden
        className={cn('mt-2 h-2.5 w-2.5 shrink-0 rounded-full', n.read ? 'bg-transparent' : 'bg-primary')}
      />
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <p className="font-medium">
          {!n.read && <span className="sr-only">Unread: </span>}
          {n.title}
        </p>
        <p className="text-sm text-text-secondary">{n.body}</p>
        <p className="text-xs text-text-secondary">
          <time dateTime={n.createdAt}>{relativeTime(n.createdAt)}</time>
        </p>
      </div>
      {n.link && (
        <Link
          href={n.link}
          onClick={() => onOpen(n)}
          className="self-center rounded-md px-3 py-2 text-sm font-medium text-primary underline-offset-4 hover:underline"
        >
          Open<span className="sr-only">: {n.title}</span>
        </Link>
      )}
    </li>
  );
}

export default function NotificationsPage() {
  const [filter, setFilter] = useState<'all' | 'unread'>('all');
  const [page, setPage] = useState(0);
  const { data, isLoading, isError } = useNotifications(filter === 'unread', page);
  const markRead = useMarkRead();
  const open = (n: AppNotification) => {
    if (!n.read) markRead.mutate(n.id);
  };

  return (
    <>
      <PageHeader
        title="Notifications"
        description="Reminders about bills, paydays, budgets and your bank connections."
        actions={
          <Button
            variant="secondary"
            disabled={!data || data.unreadCount === 0}
            loading={markRead.isPending && markRead.variables === 'all'}
            onClick={() => markRead.mutate('all')}
          >
            Mark all as read
          </Button>
        }
      />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <Segmented
          legend="Show"
          value={filter}
          onChange={(v) => {
            setFilter(v);
            setPage(0);
          }}
          options={[
            { value: 'all' as const, label: 'All' },
            { value: 'unread' as const, label: data ? `Unread (${data.unreadCount})` : 'Unread' },
          ]}
        />
        <Link href="/settings#notifications" className="text-sm font-medium text-primary underline underline-offset-4 hover:decoration-2">
          Choose which reminders you get
        </Link>
      </div>
      {isLoading && <Spinner label="Loading notifications" />}
      {isError && <Alert tone="error">Notifications couldn’t be loaded. Please try again in a moment.</Alert>}
      {data && data.items.length === 0 && (
        <EmptyState
          icon={Bell}
          title={filter === 'unread' ? 'You’re all caught up' : 'No notifications yet'}
          description="Pocketwise checks a few times a day and lets you know when a bill is coming up, payday arrives or a budget needs a look."
        />
      )}
      {data && data.items.length > 0 && (
        <Card className="overflow-hidden p-0">
          <ul className="divide-y divide-border" aria-label="Notifications">
            {data.items.map((n) => (
              <NotificationItem key={n.id} n={n} onOpen={open} />
            ))}
          </ul>
        </Card>
      )}
      {data && data.totalPages > 1 && (
        <nav aria-label="Pages" className="mt-4 flex items-center justify-between">
          <Button variant="secondary" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            Newer
          </Button>
          <span className="text-sm text-text-secondary">
            Page {page + 1} of {data.totalPages}
          </span>
          <Button variant="secondary" disabled={page + 1 >= data.totalPages} onClick={() => setPage((p) => p + 1)}>
            Older
          </Button>
        </nav>
      )}
    </>
  );
}
