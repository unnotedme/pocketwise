import type { HTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

/** A small tag. `neutral` is for facts about an item; the default green is for something worth noticing. */
export function Badge({
  className,
  tone = 'default',
  ...props
}: HTMLAttributes<HTMLSpanElement> & { tone?: 'default' | 'neutral' }) {
  return (
    <span
      className={cn(
        'inline-flex items-center rounded px-1.5 py-0.5 text-xs font-medium leading-4 whitespace-nowrap',
        tone === 'neutral'
          ? 'bg-text-primary/5 text-text-secondary'
          : 'bg-primary-light text-primary',
        className,
      )}
      {...props}
    />
  );
}
