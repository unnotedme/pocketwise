import type { NotificationPage, NotificationPreferences } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import NotificationsPage from '@/app/(app)/notifications/page';
import { NotificationsSection } from '@/components/settings/notifications-section';
import { urlBase64ToUint8Array } from '@/lib/notifications';
import { NotificationBell } from './notification-bell';

vi.mock('next/link', () => ({
  default: ({ children, href, ...rest }: { children: ReactNode; href: string }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

const page: NotificationPage = {
  items: [
    {
      id: 'n1',
      type: 'BILL_DUE',
      title: 'Hydro is due tomorrow',
      body: '$84.12 due Mon, Dec 21.',
      link: '/bills',
      createdAt: new Date(Date.now() - 2 * 3_600_000).toISOString(),
      read: false,
    },
    {
      id: 'n2',
      type: 'PAYDAY',
      title: 'Payday expected today: Paycheque',
      body: '$2,100.00 expected.',
      link: '/income',
      createdAt: new Date(Date.now() - 26 * 3_600_000).toISOString(),
      read: true,
    },
  ],
  page: 0,
  size: 20,
  totalItems: 2,
  totalPages: 1,
  unreadCount: 1,
};

const prefs: NotificationPreferences = {
  billLeadDays: 3,
  quietStart: '22:00:00',
  quietEnd: '07:00:00',
  channels: { email: true, emailVerified: true, push: false, pushDevices: false, webPush: false, webPushBrowsers: false },
  preferences: [
    { type: 'BILL_DUE', label: 'Bills coming up', inApp: true, email: true, push: true, webPush: true },
    { type: 'BUDGET_NEARING', label: 'Budget getting close', inApp: true, email: false, push: false, webPush: false },
  ],
};

const notifications = {
  list: vi.fn(async () => page),
  unreadCount: vi.fn(async () => ({ unreadCount: 1 })),
  markRead: vi.fn(async () => undefined),
  markAllRead: vi.fn(async () => undefined),
  preferences: vi.fn(async () => prefs),
  updatePreferences: vi.fn(async () => prefs),
  webPushKey: vi.fn(),
  subscribe: vi.fn(),
  unsubscribe: vi.fn(),
};
vi.mock('@/lib/api', () => ({
  api: { notifications: new Proxy({}, { get: (_t, k: string) => notifications[k as keyof typeof notifications] }) },
}));

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  vi.clearAllMocks();
  notifications.list.mockResolvedValue(page);
  notifications.preferences.mockResolvedValue(prefs);
});

describe('NotificationBell', () => {
  it('names the unread count for screen readers', async () => {
    wrap(<NotificationBell />);
    expect(await screen.findByRole('link', { name: 'Notifications, 1 unread' })).toHaveAttribute('href', '/notifications');
  });
});

describe('NotificationsPage', () => {
  it('lists notifications, marks one read when opened and can mark all read', async () => {
    const user = userEvent.setup();
    wrap(<NotificationsPage />);
    const list = await screen.findByRole('list', { name: 'Notifications' });
    const [first, second] = within(list).getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(within(list).getAllByRole('listitem')).toHaveLength(2);
    expect(first).toHaveTextContent('Unread: Hydro is due tomorrow');
    expect(first).toHaveTextContent('2 hours ago');
    expect(second).not.toHaveTextContent('Unread');

    await user.click(within(first).getByRole('link', { name: 'Open: Hydro is due tomorrow' }));
    expect(notifications.markRead).toHaveBeenCalledWith('n1');
    await user.click(within(second).getByRole('link', { name: 'Open: Payday expected today: Paycheque' }));
    expect(notifications.markRead).toHaveBeenCalledTimes(1); // already read

    await user.click(screen.getByRole('button', { name: 'Mark all as read' }));
    expect(notifications.markAllRead).toHaveBeenCalled();
  });

  it('shows a calm empty state', async () => {
    notifications.list.mockResolvedValue({ ...page, items: [], totalItems: 0, unreadCount: 0 });
    wrap(<NotificationsPage />);
    expect(await screen.findByText('No notifications yet')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Mark all as read' })).toBeDisabled();
  });
});

describe('NotificationsSection', () => {
  it('saves channel switches, lead days and quiet hours', async () => {
    notifications.updatePreferences.mockResolvedValue({ ...prefs, billLeadDays: 5 });
    const user = userEvent.setup();
    wrap(<NotificationsSection />);
    const email = await screen.findByRole('checkbox', { name: 'Bills coming up: Email' });
    expect(email).toBeChecked();
    // Browser column hidden (not configured); phone column explains why it's unavailable.
    expect(screen.queryByRole('checkbox', { name: 'Bills coming up: This browser' })).not.toBeInTheDocument();
    expect(screen.getByText('Phone notifications aren’t set up on this server yet.')).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Budget getting close: Phone' })).toBeDisabled();
    expect(screen.getByRole('checkbox', { name: 'Bills coming up: Phone' })).toBeDisabled(); // kept, but can't change here

    await user.click(email);
    const lead = screen.getByRole('spinbutton', { name: 'Remind me about bills' });
    await user.clear(lead);
    await user.type(lead, '5');
    await user.click(screen.getByRole('button', { name: 'Save notification settings' }));

    // The server echoes the saved settings (different from the initial ones): the form keeps its message.
    await waitFor(() => expect(notifications.updatePreferences).toHaveBeenCalled());
    expect(notifications.updatePreferences).toHaveBeenCalledWith({
      billLeadDays: 5,
      quietStart: '22:00',
      quietEnd: '07:00',
      preferences: [
        { type: 'BILL_DUE', inApp: true, email: false, push: true, webPush: true },
        { type: 'BUDGET_NEARING', inApp: true, email: false, push: false, webPush: false },
      ],
    });
    expect(await screen.findByText('Your notification settings were saved.')).toBeInTheDocument();
  });

  it('validates lead days and lets quiet hours be turned off', async () => {
    const user = userEvent.setup();
    wrap(<NotificationsSection />);
    const lead = await screen.findByRole('spinbutton', { name: 'Remind me about bills' });
    await user.clear(lead);
    await user.type(lead, '20');
    await user.click(screen.getByRole('checkbox', { name: /Quiet hours/ }));
    expect(screen.queryByLabelText('From')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save notification settings' }));
    expect(await screen.findByText('Choose 0 to 14 days')).toBeInTheDocument();
    expect(notifications.updatePreferences).not.toHaveBeenCalled();

    await user.clear(lead);
    await user.type(lead, '2');
    await user.click(screen.getByRole('button', { name: 'Save notification settings' }));
    await waitFor(() =>
      expect(notifications.updatePreferences).toHaveBeenCalledWith(
        expect.objectContaining({ billLeadDays: 2, quietStart: null, quietEnd: null }),
      ),
    );
  });

  it('explains unconfirmed email', async () => {
    notifications.preferences.mockResolvedValue({ ...prefs, channels: { ...prefs.channels, emailVerified: false } });
    wrap(<NotificationsSection />);
    expect(await screen.findByText('Confirm your email address to get reminders by email.')).toBeInTheDocument();
  });
});

describe('urlBase64ToUint8Array', () => {
  it('decodes base64url VAPID keys', () => {
    expect(Array.from(urlBase64ToUint8Array('AQID_-8'))).toEqual([1, 2, 3, 255, 239]);
  });
});
