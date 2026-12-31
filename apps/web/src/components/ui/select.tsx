import { forwardRef, type SelectHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

/** Native select: best keyboard/screen-reader support across browsers and assistive tech. */
export const Select = forwardRef<HTMLSelectElement, SelectHTMLAttributes<HTMLSelectElement>>(
  ({ className, children, ...props }, ref) => (
    <select
      ref={ref}
      className={cn(
        'select-chevron h-9 w-full appearance-none rounded-md border border-text-primary/15 bg-surface px-3 pr-9 text-sm text-text-primary pointer-coarse:h-11 pointer-coarse:text-base',
        'focus-visible:border-primary aria-[invalid=true]:border-danger-strong',
        className,
      )}
      {...props}
    >
      {children}
    </select>
  ),
);
Select.displayName = 'Select';
