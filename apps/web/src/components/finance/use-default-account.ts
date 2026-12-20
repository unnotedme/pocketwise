'use client';

import { useEffect } from 'react';
import type { FieldValues, Path, PathValue, UseFormReturn } from 'react-hook-form';
import { useAccounts, useCategories } from '@/lib/queries';

/** The account people use day to day: first non-archived account that counts toward available-to-spend. */
export function useEverydayAccountId(): string {
  const { data: accounts = [] } = useAccounts();
  return accounts.find((a) => !a.archived && a.includeInAvailable)?.id ?? '';
}

/**
 * Fills an account field with the everyday account once accounts have loaded, but only while the field
 * is still empty. Never resets anything else the person has typed (unlike RHF's reactive `values`).
 */
export function useDefaultAccount<T extends FieldValues>(
  form: Pick<UseFormReturn<T>, 'getValues' | 'setValue'>,
  field: Path<T>,
  enabled = true,
) {
  const everyday = useEverydayAccountId();
  const { getValues, setValue } = form;
  useEffect(() => {
    if (enabled && everyday && !getValues(field)) setValue(field, everyday as PathValue<T, Path<T>>);
  }, [enabled, everyday, field, getValues, setValue]);
}

/**
 * Native <select>s registered before their options exist (accounts/categories load async) show the
 * first option instead of the form's value. Re-apply the values once the options have loaded.
 */
export function useSyncSelectsWithOptions<T extends FieldValues>(
  form: Pick<UseFormReturn<T>, 'getValues' | 'setValue'>,
  fields: Path<T>[],
) {
  const accounts = useAccounts().data?.length ?? 0;
  const categories = useCategories().data?.length ?? 0;
  const { getValues, setValue } = form;
  const key = fields.join('|');
  useEffect(() => {
    if (!accounts && !categories) return;
    for (const f of key.split('|') as Path<T>[]) {
      const v = getValues(f);
      if (v) setValue(f, v);
    }
  }, [accounts, categories, key, getValues, setValue]);
}
