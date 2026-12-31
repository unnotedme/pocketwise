import type { HTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

/** A bordered tile, or with `flat`, an unframed page section set off by a hairline. */
export function Card({
  className,
  flat = false,
  ...props
}: HTMLAttributes<HTMLDivElement> & { flat?: boolean }) {
  return (
    <div
      className={cn(
        flat ? 'border-t border-border pt-6' : 'rounded-lg border border-border bg-surface p-5',
        className,
      )}
      {...props}
    />
  );
}

export function CardHeader({ className, ...props }: HTMLAttributes<HTMLDivElement>) {
  return <div className={cn('mb-3 flex flex-col gap-0.5', className)} {...props} />;
}

export function CardTitle({ className, ...props }: HTMLAttributes<HTMLHeadingElement>) {
  return <h2 className={cn('text-base font-semibold', className)} {...props} />;
}

export function CardDescription({ className, ...props }: HTMLAttributes<HTMLParagraphElement>) {
  return <p className={cn('text-sm text-text-secondary', className)} {...props} />;
}
