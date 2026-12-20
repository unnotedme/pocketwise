import type { BillOccurrenceStatus, IncomeOccurrenceStatus } from '@pocketwise/types';
import { Badge } from '@/components/ui/badge';
import { cn } from '@/lib/utils';

const BILL: Record<BillOccurrenceStatus, { label: string; className: string }> = {
  UPCOMING: { label: 'Upcoming', className: 'bg-background text-text-secondary border border-border' },
  DUE: { label: 'Due today', className: 'bg-warning/20 text-text-primary' },
  // Calm wording: "Past due", never alarming red fills.
  OVERDUE: { label: 'Past due', className: 'bg-danger/15 text-danger-strong' },
  PAID: { label: 'Paid', className: 'bg-success/15 text-success' },
  SKIPPED: { label: 'Skipped', className: 'bg-background text-text-secondary border border-border' },
};

export function BillStatusBadge({ status, className }: { status: BillOccurrenceStatus; className?: string }) {
  const s = BILL[status];
  return <Badge className={cn(s.className, className)}>{s.label}</Badge>;
}

export function IncomeStatusBadge({
  status,
  late,
  className,
}: {
  status: IncomeOccurrenceStatus;
  late?: boolean;
  className?: string;
}) {
  if (status === 'RECEIVED') return <Badge className={cn('bg-success/15 text-success', className)}>Received</Badge>;
  if (status === 'MISSED')
    return <Badge className={cn('border border-border bg-background text-text-secondary', className)}>Not received</Badge>;
  return late ? (
    <Badge className={cn('bg-warning/20 text-text-primary', className)}>Not confirmed yet</Badge>
  ) : (
    <Badge className={cn('border border-border bg-background text-text-secondary', className)}>Expected</Badge>
  );
}
