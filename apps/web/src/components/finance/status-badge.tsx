import type { BillOccurrenceStatus, IncomeOccurrenceStatus } from '@pocketwise/types';
import { Badge } from '@/components/ui/badge';
import { cn } from '@/lib/utils';

const BILL: Record<BillOccurrenceStatus, { label: string; className: string }> = {
  // The usual state stays quiet, so the ones that need a look stand out.
  UPCOMING: { label: 'Upcoming', className: 'bg-transparent px-0 font-normal text-text-secondary' },
  DUE: { label: 'Due today', className: 'bg-warning/20 text-text-primary' },
  // Calm wording: "Past due", never alarming red fills.
  OVERDUE: { label: 'Past due', className: 'bg-danger/10 text-danger-strong' },
  PAID: { label: 'Paid', className: 'bg-success/10 text-success' },
  SKIPPED: { label: 'Skipped', className: 'bg-text-primary/5 text-text-secondary' },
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
  if (status === 'RECEIVED') return <Badge className={cn('bg-success/10 text-success', className)}>Received</Badge>;
  if (status === 'MISSED')
    return <Badge tone="neutral" className={className}>Not received</Badge>;
  return late ? (
    <Badge className={cn('bg-warning/20 text-text-primary', className)}>Not confirmed yet</Badge>
  ) : (
    <Badge className={cn('bg-transparent px-0 font-normal text-text-secondary', className)}>Expected</Badge>
  );
}
