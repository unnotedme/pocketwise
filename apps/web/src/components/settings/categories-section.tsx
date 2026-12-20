'use client';

import { zodResolver } from '@hookform/resolvers/zod';
import type { Category, CategoryKind } from '@pocketwise/types';
import { categorySchema, type CategoryInput } from '@pocketwise/validation';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { CategoryLabel } from '@/components/finance/category-label';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useCategories, useInvalidateFinance } from '@/lib/queries';

/** Built-in categories are read-only; people can add their own and archive them. */
export function CategoriesSection() {
  const { data: categories = [], isLoading } = useCategories();
  const invalidate = useInvalidateFinance();
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, reset, setError, formState: { errors, isSubmitting } } = useForm<CategoryInput>({
    resolver: zodResolver(categorySchema),
    defaultValues: { name: '', kind: 'EXPENSE' },
  });
  const custom = categories.filter((c) => !c.system);

  const toggleArchive = async (c: Category) => {
    setFormError(null);
    try {
      await api.categories.update(c.id, { archived: !c.archived });
      await invalidate();
    } catch (e) {
      setFormError(applyApiError(e));
    }
  };

  return (
    <div className="flex flex-col gap-4">
      {formError && <Alert tone="error">{formError}</Alert>}
      <form
        noValidate
        className="grid gap-3 sm:grid-cols-[2fr_1fr_auto] sm:items-end"
        onSubmit={handleSubmit(async (raw) => {
          setFormError(null);
          const v = categorySchema.parse(raw);
          try {
            await api.categories.create({ name: v.name, kind: v.kind as CategoryKind });
            await invalidate();
            reset();
          } catch (e) {
            setFormError(applyApiError(e, setError));
          }
        })}
      >
        <Field label="New category" error={errors.name?.message}>
          <Input autoComplete="off" placeholder="e.g. Pet care" {...register('name')} />
        </Field>
        <Field label="For" error={errors.kind?.message}>
          <Select {...register('kind')}>
            <option value="EXPENSE">Spending</option>
            <option value="INCOME">Income</option>
          </Select>
        </Field>
        <Button type="submit" loading={isSubmitting}>Add</Button>
      </form>
      {!isLoading && custom.length === 0 && (
        <p className="text-sm text-text-secondary">You’re using the built-in categories. Add your own any time.</p>
      )}
      {custom.length > 0 && (
        <ul className="divide-y divide-border rounded-md border border-border">
          {custom.map((c) => (
            <li key={c.id} className="flex items-center justify-between gap-3 px-4 py-2">
              <span className={c.archived ? 'opacity-60' : undefined}>
                <CategoryLabel category={c} />
                <span className="ml-2 text-xs text-text-secondary">{c.kind === 'INCOME' ? 'Income' : 'Spending'}{c.archived ? ' · archived' : ''}</span>
              </span>
              <Button size="sm" variant="ghost" onClick={() => toggleArchive(c)}>
                {c.archived ? 'Restore' : 'Archive'}
              </Button>
            </li>
          ))}
        </ul>
      )}
      <p className="text-sm text-text-secondary">Archived categories stay on past transactions but aren’t offered for new ones.</p>
    </div>
  );
}
