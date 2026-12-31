'use client';

import { cn } from '@/lib/utils';
import { zodResolver } from '@hookform/resolvers/zod';
import { quickAddSchema, type QuickAddInput } from '@pocketwise/validation';
import { Plus } from 'lucide-react';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogTrigger } from '@/components/ui/dialog';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useAccounts, useCategories, useInvalidateFinance } from '@/lib/queries';
import { AccountSelect, CategorySelect } from './pickers';
import { useDefaultAccount } from './use-default-account';

/** Fast capture: amount + description, optional category/account. Dated today, recorded as an expense. */
export function QuickAddForm({ onDone }: { onDone: (description: string) => void }) {
  const invalidate = useInvalidateFinance();
  const { data: categories = [] } = useCategories();
  const { data: accounts = [] } = useAccounts();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<QuickAddInput>({
    resolver: zodResolver(quickAddSchema),
    defaultValues: { amount: '', description: '', categoryId: '', accountId: '' },
  });
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = form;
  useDefaultAccount(form, 'accountId');

  return (
    <form
      noValidate
      className="flex flex-col gap-4"
      onSubmit={handleSubmit(async (raw) => {
        setFormError(null);
        const v = quickAddSchema.parse(raw);
        try {
          await api.transactions.create({
            amount: v.amount,
            description: v.description,
            categoryId: v.categoryId ?? null,
            accountId: v.accountId ?? null,
          });
          await invalidate();
          onDone(v.description);
        } catch (e) {
          setFormError(applyApiError(e, setError));
        }
      })}
    >
      {formError && <Alert tone="error">{formError}</Alert>}
      <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] gap-3">
        <Field label="Amount" error={errors.amount?.message}>
          <Input inputMode="decimal" autoComplete="off" placeholder="0.00" autoFocus {...register('amount')} />
        </Field>
        <Field label="What for?" error={errors.description?.message}>
          <Input autoComplete="off" placeholder="e.g. Coffee" {...register('description')} />
        </Field>
      </div>
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Category (optional)" error={errors.categoryId?.message}>
          <CategorySelect categories={categories} kinds={['EXPENSE']} {...register('categoryId')} />
        </Field>
        <Field label="Account (optional)" error={errors.accountId?.message}>
          <AccountSelect accounts={accounts} {...register('accountId')} />
        </Field>
      </div>
      <Button type="submit" loading={isSubmitting}>
        Add expense
      </Button>
    </form>
  );
}

/** Opens the quick-add dialog. `row` matches the sidebar links; `button` is the compact header button. */
export function QuickAddButton({ className, appearance = 'button' }: { className?: string; appearance?: 'button' | 'row' }) {
  const [open, setOpen] = useState(false);
  const [announcement, setAnnouncement] = useState('');
  return (
    <>
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogTrigger asChild>
          {appearance === 'row' ? (
            <button
              type="button"
              className={cn('flex min-h-8 w-full cursor-pointer items-center gap-2 rounded-sm px-1.5 text-sm font-medium text-primary transition-colors hover:bg-text-primary/[0.04] pointer-coarse:min-h-11', className)}
            >
              <span aria-hidden className="flex h-5 w-5 items-center justify-center rounded-full bg-primary text-primary-foreground">
                <Plus className="h-3.5 w-3.5" strokeWidth={2.5} />
              </span>
              Add expense
            </button>
          ) : (
            <Button size="sm" className={className}>
              <Plus className="h-4 w-4" aria-hidden />
              Add expense
            </Button>
          )}
        </DialogTrigger>
        <DialogContent title="Add an expense" description="Dated today. Add details later if you like.">
          <QuickAddForm
            onDone={(description) => {
              setOpen(false);
              setAnnouncement(`Added “${description}”.`);
            }}
          />
        </DialogContent>
      </Dialog>
      <p className="sr-only" role="status" aria-live="polite">
        {announcement}
      </p>
    </>
  );
}
