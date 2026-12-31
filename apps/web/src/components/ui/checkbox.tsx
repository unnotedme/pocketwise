import { forwardRef, useId, type InputHTMLAttributes, type ReactNode } from 'react';
import { cn } from '@/lib/utils';

/** Native checkbox with a 44px touch target and an optional hint. */
export const Checkbox = forwardRef<
  HTMLInputElement,
  Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> & { label: ReactNode; hint?: ReactNode }
>(({ label, hint, className, id, ...props }, ref) => {
  const generated = useId();
  const inputId = id ?? generated;
  const hintId = hint ? `${inputId}-hint` : undefined;
  return (
    <div className={cn('flex items-start gap-2.5', className)}>
      <input
        ref={ref}
        id={inputId}
        type="checkbox"
        aria-describedby={hintId}
        className="mt-1 h-4 w-4 pointer-coarse:h-5 pointer-coarse:w-5 shrink-0 cursor-pointer rounded border-border accent-[var(--color-primary)]"
        {...props}
      />
      <div className="flex flex-col">
        <label htmlFor={inputId} className="cursor-pointer text-sm font-medium leading-6">
          {label}
        </label>
        {hint && (
          <p id={hintId} className="text-sm text-text-secondary">
            {hint}
          </p>
        )}
      </div>
    </div>
  );
});
Checkbox.displayName = 'Checkbox';
