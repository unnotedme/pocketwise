import type { Category } from '@pocketwise/types';
import { cn } from '@/lib/utils';

/** Colour dot + name. Colour is decorative; the name always carries the meaning. */
export function CategoryLabel({ category, className }: { category?: Category | null; className?: string }) {
  return (
    <span className={cn('inline-flex items-center gap-2 text-sm', className)}>
      <span
        aria-hidden
        className="h-2.5 w-2.5 shrink-0 rounded-full"
        style={{ backgroundColor: category?.color ?? 'var(--color-border)' }}
      />
      <span className={category ? undefined : 'text-text-secondary'}>{category?.name ?? 'Uncategorized'}</span>
    </span>
  );
}

export function useCategoryMap(categories: Category[] | undefined): Map<string, Category> {
  return new Map((categories ?? []).map((c) => [c.id, c]));
}
