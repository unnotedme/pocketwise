import { forwardRef, type InputHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

export const Input = forwardRef<HTMLInputElement, InputHTMLAttributes<HTMLInputElement>>(
  ({ className, ...props }, ref) => (
    <input
      ref={ref}
      className={cn(
        'h-9 w-full rounded-md border border-text-primary/15 bg-surface px-3 text-sm text-text-primary placeholder:text-text-secondary/90 pointer-coarse:h-11 pointer-coarse:text-base',
        'transition-colors focus-visible:border-primary aria-[invalid=true]:border-danger-strong disabled:opacity-60',
        'file:mr-3 file:h-full file:cursor-pointer file:border-0 file:bg-transparent file:font-medium file:text-primary',
        className,
      )}
      {...props}
    />
  ),
);
Input.displayName = 'Input';
