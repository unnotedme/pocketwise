import type { LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

export function EmptyState({
  icon: Icon,
  title,
  description,
  action,
  className,
}: {
  icon: LucideIcon;
  title: string;
  description: ReactNode;
  action?: ReactNode;
  className?: string;
}) {
  return (
    <div
      className={cn(
        'flex flex-col items-center gap-2 rounded-lg bg-background px-6 py-12 text-center',
        className,
      )}
    >
      <Icon className="mb-1 h-6 w-6 text-text-secondary" strokeWidth={1.5} aria-hidden />
      <h2 className="text-base font-semibold">{title}</h2>
      <div className="max-w-md text-sm text-text-secondary">{description}</div>
      {action && <div className="mt-2">{action}</div>}
    </div>
  );
}
