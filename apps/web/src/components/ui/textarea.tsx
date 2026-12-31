import { forwardRef, type TextareaHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';

export const Textarea = forwardRef<
  HTMLTextAreaElement,
  TextareaHTMLAttributes<HTMLTextAreaElement>
>(({ className, ...props }, ref) => (
  <textarea
    ref={ref}
    rows={3}
    className={cn(
      'w-full rounded-md border border-text-primary/15 bg-surface px-3 py-2 text-sm text-text-primary placeholder:text-text-secondary/90 pointer-coarse:text-base',
      'focus-visible:border-primary aria-[invalid=true]:border-danger-strong',
      className,
    )}
    {...props}
  />
));
Textarea.displayName = 'Textarea';
