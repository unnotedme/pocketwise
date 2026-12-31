'use client';

import { useId } from 'react';
import { cn } from '@/lib/utils';

/** Accessible single-choice toggle built on native radio inputs (arrow keys work out of the box). */
export function Segmented<T extends string>({
  legend,
  value,
  onChange,
  options,
  className,
  hideLegend = false,
}: {
  legend: string;
  value: T;
  onChange: (value: T) => void;
  options: readonly { value: T; label: string }[];
  className?: string;
  /** Keeps the legend for screen readers only, when the options speak for themselves. */
  hideLegend?: boolean;
}) {
  const name = useId();
  return (
    <fieldset className={cn('flex flex-col gap-1.5', className)}>
      <legend className={hideLegend ? 'sr-only' : 'mb-1.5 text-sm font-medium'}>{legend}</legend>
      <div className="grid auto-cols-fr grid-flow-col gap-0.5 rounded-md bg-text-primary/5 p-0.5">
        {options.map((o) => (
          <label
            key={o.value}
            className={cn(
              'flex min-h-8 cursor-pointer items-center justify-center rounded-sm px-3 text-center text-sm pointer-coarse:min-h-10 font-medium transition-colors',
              'has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-focus-ring',
              value === o.value
                ? 'bg-surface text-text-primary shadow-soft'
                : 'text-text-secondary hover:text-text-primary',
            )}
          >
            <input
              type="radio"
              name={name}
              value={o.value}
              checked={value === o.value}
              onChange={() => onChange(o.value)}
              className="sr-only"
            />
            {o.label}
          </label>
        ))}
      </div>
    </fieldset>
  );
}
