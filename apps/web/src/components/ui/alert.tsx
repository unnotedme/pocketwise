import { cva, type VariantProps } from 'class-variance-authority';
import { AlertCircle, CheckCircle2, Info } from 'lucide-react';
import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

const alertVariants = cva('flex gap-3 rounded-md border p-4 text-sm', {
  variants: {
    tone: {
      info: 'border-primary-light bg-primary-light/50 text-text-primary',
      success: 'border-success/30 bg-success/10 text-text-primary',
      error: 'border-danger/40 bg-danger/10 text-text-primary',
    },
  },
  defaultVariants: { tone: 'info' },
});

const icons = { info: Info, success: CheckCircle2, error: AlertCircle };

export function Alert({
  tone = 'info',
  title,
  children,
  className,
}: VariantProps<typeof alertVariants> & { title?: string; children?: ReactNode; className?: string }) {
  const Icon = icons[tone ?? 'info'];
  return (
    <div role={tone === 'error' ? 'alert' : 'status'} className={cn(alertVariants({ tone }), className)}>
      <Icon className={cn('mt-0.5 h-5 w-5 shrink-0', tone === 'error' ? 'text-danger-strong' : 'text-primary')} aria-hidden />
      <div className="flex flex-col gap-1">
        {title && <p className="font-medium">{title}</p>}
        {children && <div>{children}</div>}
      </div>
    </div>
  );
}
