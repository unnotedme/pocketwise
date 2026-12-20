import { forwardRef, type InputHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

export const Input = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(({ className, ...props }, ref) => (
  <input
    ref={ref}
    className={cn(
      'h-11 w-full rounded-md border border-border bg-surface px-3 text-base text-text-primary placeholder:text-text-secondary/80',
      'transition-colors focus-visible:border-primary aria-[invalid=true]:border-danger-strong disabled:opacity-60',
      className,
    )}
    {...props}
  />
));
Input.displayName = 'Input';
