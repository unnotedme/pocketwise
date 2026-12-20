'use client';

import type { Account, Category, CategoryKind } from '@pocketwise/types';
import { forwardRef, type SelectHTMLAttributes } from 'react';
import { Select } from '@/components/ui/select';

type SelectProps = SelectHTMLAttributes<HTMLSelectElement>;

/** Active categories of one kind; an archived category stays selectable only if it's the current value. */
export const CategorySelect = forwardRef<
  HTMLSelectElement,
  SelectProps & { categories: Category[]; kinds: CategoryKind[]; current?: string | null; emptyLabel?: string }
>(({ categories, kinds, current, emptyLabel = 'Uncategorized', ...props }, ref) => {
  const visible = categories.filter((c) => kinds.includes(c.kind) && (!c.archived || c.id === current));
  const groups = kinds.map((k) => ({ kind: k, items: visible.filter((c) => c.kind === k) }));
  return (
    <Select ref={ref} {...props}>
      <option value="">{emptyLabel}</option>
      {groups.length === 1
        ? groups[0]!.items.map((c) => (
            <option key={c.id} value={c.id}>
              {c.name}
            </option>
          ))
        : groups.map((g) => (
            <optgroup key={g.kind} label={g.kind === 'EXPENSE' ? 'Spending categories (refund)' : 'Income categories'}>
              {g.items.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </optgroup>
          ))}
    </Select>
  );
});
CategorySelect.displayName = 'CategorySelect';

export const AccountSelect = forwardRef<
  HTMLSelectElement,
  SelectProps & { accounts: Account[]; current?: string | null; emptyLabel?: string | null }
>(({ accounts, current, emptyLabel = 'No account', ...props }, ref) => {
  const visible = accounts.filter((a) => !a.archived || a.id === current);
  return (
    <Select ref={ref} {...props}>
      {emptyLabel !== null && <option value="">{emptyLabel}</option>}
      {visible.map((a) => (
        <option key={a.id} value={a.id}>
          {a.name}
          {a.mask ? ` ••${a.mask}` : ''} ({a.currency})
        </option>
      ))}
    </Select>
  );
});
AccountSelect.displayName = 'AccountSelect';
