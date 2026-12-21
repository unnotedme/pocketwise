import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { fireEvent, render, screen, waitFor } from '@testing-library/react-native';
import NotificationsScreen from '../app/notifications';
import { NotificationSettingsForm } from '../app/notification-settings';
import { mobileRoute, safeLink } from '@/lib/push';

const mockPush = jest.fn();
const mockMarkRead = jest.fn();
const mockMarkAll = jest.fn();
const mockUpdate = jest.fn();
let mockList: unknown;

jest.mock('expo-router', () => ({ useRouter: () => ({ push: mockPush }), router: { push: jest.fn() } }));
jest.mock('expo-device', () => ({ isDevice: false }));
jest.mock('expo-notifications', () => ({ AndroidImportance: { DEFAULT: 3 } }));
jest.mock('@/lib/api', () => ({
  api: {
    notifications: {
      list: async () => mockList,
      markRead: (...a: unknown[]) => mockMarkRead(...a),
      markAllRead: (...a: unknown[]) => mockMarkAll(...a),
      updatePreferences: (...a: unknown[]) => mockUpdate(...a),
      subscribe: jest.fn(),
      unsubscribe: jest.fn(),
    },
  },
}));

const page = {
  items: [
    { id: 'n1', type: 'BILL_DUE', title: 'Hydro is due tomorrow', body: '$84.12 due Mon, Dec 21.', link: '/bills', createdAt: new Date().toISOString(), read: false },
    { id: 'n2', type: 'PAYDAY', title: 'Payday expected today', body: '$2,100.00 expected.', link: '/income', createdAt: new Date().toISOString(), read: true },
  ],
  page: 0, size: 50, totalItems: 2, totalPages: 1, unreadCount: 1,
};

const prefs = {
  billLeadDays: 3,
  quietStart: '22:00:00',
  quietEnd: '07:00:00',
  channels: { email: true, emailVerified: true, push: false, pushDevices: false, webPush: true, webPushBrowsers: false },
  preferences: [{ type: 'BILL_DUE', label: 'Bills coming up', inApp: true, email: true, push: true, webPush: true }],
};

let qc: QueryClient;
afterEach(() => qc.clear());
function wrap(ui: React.ReactElement) {
  qc = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  jest.clearAllMocks();
  mockList = page;
  mockMarkRead.mockResolvedValue(undefined);
  mockMarkAll.mockResolvedValue(undefined);
  mockUpdate.mockResolvedValue(prefs);
});

describe('NotificationsScreen', () => {
  it('announces unread items, marks them read and opens the matching screen', async () => {
    await wrap(<NotificationsScreen />);
    const unread = await screen.findByLabelText(/^Unread\. Hydro is due tomorrow/);
    await fireEvent.press(unread);
    await waitFor(() => expect(mockMarkRead).toHaveBeenCalledWith('n1'));
    expect(mockPush).toHaveBeenCalledWith('/calendar');
    await fireEvent.press(screen.getByLabelText(/^Payday expected today/));
    expect(mockMarkRead).toHaveBeenCalledTimes(1);
    await fireEvent.press(screen.getByRole('button', { name: 'Mark all as read' }));
    await waitFor(() => expect(mockMarkAll).toHaveBeenCalled());
  });

  it('shows a calm empty state', async () => {
    mockList = { ...page, items: [], unreadCount: 0, totalItems: 0 };
    await wrap(<NotificationsScreen />);
    expect(await screen.findByText('No notifications yet')).toBeTruthy();
    expect(screen.queryByRole('button', { name: 'Mark all as read' })).toBeNull();
  });
});

describe('NotificationSettingsForm', () => {
  it('saves switches, lead days and quiet hours', async () => {
    await wrap(<NotificationSettingsForm prefs={prefs as never} />);
    await fireEvent(screen.getAllByRole('switch', { name: 'Email' })[0]!, 'valueChange', false);
    await fireEvent.press(screen.getByRole('radio', { name: '5' }));
    await fireEvent(screen.getByRole('switch', { name: 'Quiet hours (10 pm to 7 am)' }), 'valueChange', false);
    await fireEvent.press(screen.getByRole('button', { name: 'Save reminder settings' }));
    await waitFor(() =>
      expect(mockUpdate).toHaveBeenCalledWith({
        billLeadDays: 5,
        quietStart: null,
        quietEnd: null,
        preferences: [{ type: 'BILL_DUE', inApp: true, email: false, push: true, webPush: true }],
      }),
    );
    expect(await screen.findByText('Saved.')).toBeTruthy();
  });

  it('is honest about phone notifications that cannot work here', async () => {
    await wrap(<NotificationSettingsForm prefs={prefs as never} />);
    await fireEvent.press(screen.getByRole('button', { name: 'Turn on phone notifications' }));
    expect(await screen.findByText(/coming soon|need a real device/)).toBeTruthy();
  });
});

describe('push links', () => {
  it('only follows app paths and maps them to mobile screens', () => {
    expect(safeLink('/bills')).toBe('/bills');
    expect(safeLink('//evil.example')).toBeNull();
    expect(safeLink('https://evil.example')).toBeNull();
    expect(safeLink(42)).toBeNull();
    expect(mobileRoute('/bills')).toBe('/calendar');
    expect(mobileRoute('/transactions')).toBe('/activity');
    expect(mobileRoute(null)).toBe('/notifications');
  });
});
