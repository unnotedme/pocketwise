import { cn } from '@/lib/utils';

export function Logo({ className }: { className?: string }) {
  return (
    <span
      className={cn('inline-flex items-center gap-2 font-semibold text-text-primary', className)}
    >
      <svg viewBox="0 0 32 32" className="h-6 w-6" aria-hidden="true">
        <rect width="32" height="32" rx="10" fill="#315641" />
        <path
          d="M9 13.5c0-2.5 2-4.5 4.5-4.5h5c2.5 0 4.5 2 4.5 4.5V20a3 3 0 0 1-3 3h-8a3 3 0 0 1-3-3v-6.5Z"
          fill="#DCE9DF"
        />
        <circle cx="19.5" cy="16.5" r="1.75" fill="#C98267" />
      </svg>
      <span className="text-[0.9375rem] tracking-tight">Pocketwise</span>
    </span>
  );
}
