import { cn } from '@/lib/utils';

/**
 * A plain progress bar. The label always carries the meaning in words, so colour is never the only
 * signal (WCAG 1.4.1). Tones stay calm: no red for "over", just a different shade.
 */
export function ProgressBar({
  percent,
  label,
  tone = 'default',
}: {
  percent: number;
  label: string;
  tone?: 'default' | 'nearing' | 'over';
}) {
  const width = Math.max(0, Math.min(100, percent));
  return (
    <div
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={width}
      className="h-2.5 w-full overflow-hidden rounded-full bg-background ring-1 ring-inset ring-border"
    >
      <div
        className={cn(
          'h-full rounded-full transition-[width]',
          tone === 'default' && 'bg-primary',
          tone === 'nearing' && 'bg-warning',
          tone === 'over' && 'bg-accent',
        )}
        style={{ width: `${width}%` }}
      />
    </div>
  );
}
