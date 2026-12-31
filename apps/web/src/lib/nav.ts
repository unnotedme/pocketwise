import {
  ArrowLeftRight,
  BarChart3,
  CalendarDays,
  Landmark,
  LayoutDashboard,
  PiggyBank,
  Receipt,
  Settings,
  Target,
  TrendingUp,
  Users,
  Wallet,
  type LucideIcon,
} from 'lucide-react';

export interface NavItem {
  href: string;
  label: string;
  icon: LucideIcon;
  /** Roadmap phase in which the module ships; undefined = available now. */
  phase?: number;
  summary: string;
}

export const NAV_GROUPS: { label?: string; items: NavItem[] }[] = [
  {
    items: [
      {
        href: '/dashboard',
        label: 'Dashboard',
        icon: LayoutDashboard,
        summary: 'Your financial overview.',
      },
    ],
  },
  {
    label: 'Money',
    items: [
      {
        href: '/transactions',
        label: 'Transactions',
        icon: ArrowLeftRight,
        summary: 'Add, categorize and search what you spend and receive.',
      },
      {
        href: '/income',
        label: 'Income',
        icon: Wallet,
        summary: 'Income sources and upcoming paydays.',
      },
      {
        href: '/bills',
        label: 'Bills',
        icon: Receipt,
        summary: 'Recurring bills, due dates and payments.',
      },
      {
        href: '/accounts',
        label: 'Accounts',
        icon: Landmark,
        summary: 'Your accounts and their balances.',
      },
    ],
  },
  {
    label: 'Planning',
    items: [
      {
        href: '/budgets',
        label: 'Budgets',
        icon: Target,
        summary:
          'Monthly and category budgets with clear, judgment-free progress, personal and shared.',
      },
      {
        href: '/savings',
        label: 'Savings goals',
        icon: PiggyBank,
        summary:
          'Set goals and see how monthly contributions add up. Planned contributions reduce available-to-spend.',
      },
      {
        href: '/forecast',
        label: 'Plan ahead',
        icon: TrendingUp,
        summary: 'Your balance in the weeks ahead, and whether a purchase fits.',
      },
      {
        href: '/calendar',
        label: 'Calendar',
        icon: CalendarDays,
        summary: 'Paydays, bill due dates and daily spending on one calendar.',
      },
      {
        href: '/reports',
        label: 'Reports',
        icon: BarChart3,
        summary: 'Income and spending over time, by category, and personal vs shared.',
      },
    ],
  },
  {
    label: 'You',
    items: [
      {
        href: '/household',
        label: 'Household',
        icon: Users,
        summary:
          'Invite a partner, share bills and budgets, and split costs fairly — private spending stays private.',
      },
      {
        href: '/settings',
        label: 'Settings',
        icon: Settings,
        summary: 'Profile, preferences, security and privacy.',
      },
    ],
  },
];

export const NAV_ITEMS: NavItem[] = NAV_GROUPS.flatMap((g) => g.items);

export function navItem(href: string): NavItem {
  const item = NAV_ITEMS.find((i) => i.href === href);
  if (!item) throw new Error(`Unknown nav item ${href}`);
  return item;
}
