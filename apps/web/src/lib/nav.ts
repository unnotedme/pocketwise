import {
  ArrowLeftRight,
  CalendarDays,
  Home,
  LayoutDashboard,
  PiggyBank,
  Receipt,
  Settings,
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

export const NAV_ITEMS: NavItem[] = [
  { href: '/dashboard', label: 'Dashboard', icon: LayoutDashboard, summary: 'Your financial overview.' },
  { href: '/transactions', label: 'Transactions', icon: ArrowLeftRight, phase: 2, summary: 'Add, categorize and search expenses in seconds, with private and shared ownership.' },
  { href: '/income', label: 'Income', icon: Wallet, phase: 2, summary: 'Track salaries and other income, with upcoming paydays generated automatically.' },
  { href: '/bills', label: 'Bills', icon: Receipt, phase: 2, summary: 'Recurring bills with due dates, reminders and payment history.' },
  { href: '/calendar', label: 'Calendar', icon: CalendarDays, phase: 2, summary: 'Paydays, bill due dates and savings contributions on one calendar.' },
  { href: '/household', label: 'Household', icon: Users, phase: 3, summary: 'Invite a partner, share bills and budgets, and split costs fairly — private spending stays private.' },
  { href: '/budgets', label: 'Budgets & Reports', icon: Home, phase: 2, summary: 'Monthly and category budgets with clear, judgment-free progress.' },
  { href: '/savings', label: 'Savings Goals', icon: PiggyBank, phase: 2, summary: 'Set goals and see how monthly contributions add up.' },
  { href: '/settings', label: 'Settings', icon: Settings, summary: 'Profile, preferences, security and privacy.' },
];

export function navItem(href: string): NavItem {
  const item = NAV_ITEMS.find((i) => i.href === href);
  if (!item) throw new Error(`Unknown nav item ${href}`);
  return item;
}
