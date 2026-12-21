import type { TransactionDirection } from '@pocketwise/types';
import { money } from '@/lib/format';
import { cn } from '@/lib/utils';

/**
 * Tabular, signed money. Income shows "+" in green; spending is shown plainly (never in red:
 * spending money isn't a mistake).
 */
export function Amount({
  value,
  currency,
  direction,
  className,
}: {
  value: string;
  currency: string;
  direction?: TransactionDirection;
  className?: string;
}) {
  const text = money(value, currency);
  return (
    <span
      className={cn(
        'tabular-nums whitespace-nowrap',
        direction === 'CREDIT' && 'text-success',
        direction === 'TRANSFER' && 'text-text-secondary',
        className,
      )}
    >
      {direction === 'CREDIT' ? `+${text}` : text}
    </span>
  );
}
