'use client';

import type { CategoryRule } from '@pocketwise/types';
import { ArrowLeft, Pencil, Trash2, Wand2 } from 'lucide-react';
import Link from 'next/link';
import { useState, type FormEvent } from 'react';
import { CategorySelect } from '@/components/finance/pickers';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Checkbox } from '@/components/ui/checkbox';
import { EmptyState } from '@/components/ui/empty-state';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { PageHeader } from '@/components/ui/page-header';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useCategories, useCategoryRules, useInvalidateFinance } from '@/lib/queries';

export default function CategoryRulesPage() {
  const rules = useCategoryRules();
  const invalidate = useInvalidateFinance();
  const [editing, setEditing] = useState<CategoryRule | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);

  const remove = async (rule: CategoryRule) => {
    setActionError(null);
    try {
      await api.categoryRules.remove(rule.id);
      setConfirmDelete(null);
      setNotice(`Removed the rule for “${rule.matchText}”. Transactions it already categorized keep their category.`);
      await invalidate();
    } catch (e) {
      setActionError(applyApiError(e));
    }
  };

  return (
    <>
      <Link href="/transactions" className="mb-2 inline-flex min-h-6 items-center gap-1 text-sm text-text-secondary hover:text-text-primary pointer-coarse:min-h-11">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Transactions
      </Link>
      <PageHeader
        title="Category rules"
        description="Teach Pocketwise once: when a description contains some text, it gets the category you choose. Rules apply to new transactions you add, import or sync."
      />
      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,1.3fr)]">
        <Card className="self-start border-transparent bg-background">
          <CardHeader>
            <CardTitle>{editing ? `Edit “${editing.matchText}”` : 'Add a rule'}</CardTitle>
            <CardDescription>If more than one rule matches, the longest text wins — so “tim hortons” beats “tim”.</CardDescription>
          </CardHeader>
          <RuleForm
            key={editing?.id ?? 'new'}
            rule={editing}
            onDone={(message) => {
              setEditing(null);
              setNotice(message);
            }}
            onCancel={editing ? () => setEditing(null) : undefined}
          />
        </Card>

        <section aria-labelledby="rules-heading">
          <h2 id="rules-heading" className="mb-2 text-base">Your rules</h2>
          <div aria-live="polite">{notice && <Alert tone="success" className="mb-4">{notice}</Alert>}</div>
          {actionError && <Alert tone="error" className="mb-4">{actionError}</Alert>}
          {rules.error && <Alert tone="error">We couldn’t load your rules. Please try again.</Alert>}
          {rules.isLoading && <Spinner label="Loading rules" />}
          {rules.data?.length === 0 && (
            <EmptyState icon={Wand2} title="No rules yet" description="Try one for a store you visit often, like “sobeys” → Groceries." />
          )}
          {rules.data && rules.data.length > 0 && (
            <ul className="divide-y divide-border">
                {rules.data.map((r) => (
                  <li key={r.id} className="flex flex-col gap-2 py-2.5 sm:flex-row sm:items-center sm:justify-between">
                    <p className="min-w-0">
                      <span className="text-text-secondary">Contains </span>
                      <span className="font-medium break-words">“{r.matchText}”</span>
                      <span className="text-text-secondary"> → </span>
                      <span className="font-medium">{r.categoryName}</span>
                    </p>
                    <div className="flex shrink-0 flex-wrap gap-1">
                      <Button size="sm" variant="ghost" onClick={() => { setEditing(r); setNotice(null); }}>
                        <Pencil className="h-4 w-4" aria-hidden /> Edit
                      </Button>
                      {confirmDelete === r.id ? (
                        <>
                          <Button size="sm" variant="danger" onClick={() => remove(r)}>Remove rule</Button>
                          <Button size="sm" variant="ghost" onClick={() => setConfirmDelete(null)}>Keep</Button>
                        </>
                      ) : (
                        <Button size="sm" variant="ghost" aria-label={`Remove the rule for ${r.matchText}`} onClick={() => setConfirmDelete(r.id)}>
                          <Trash2 className="h-4 w-4" aria-hidden /> Remove
                        </Button>
                      )}
                    </div>
                  </li>
                ))}
              </ul>
                      )}
        </section>
      </div>
    </>
  );
}

function RuleForm({ rule, onDone, onCancel }: { rule: CategoryRule | null; onDone: (message: string) => void; onCancel?: () => void }) {
  const { data: categories = [] } = useCategories();
  const invalidate = useInvalidateFinance();
  const [matchText, setMatchText] = useState(rule?.matchText ?? '');
  const [categoryId, setCategoryId] = useState(rule?.categoryId ?? '');
  const [applyToExisting, setApplyToExisting] = useState(true);
  const [errors, setErrors] = useState<{ matchText?: string; categoryId?: string; form?: string }>({});
  const [saving, setSaving] = useState(false);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const next: typeof errors = {};
    if (matchText.trim().length < 2) next.matchText = 'Enter at least 2 characters.';
    if (!categoryId) next.categoryId = 'Choose a category.';
    setErrors(next);
    if (Object.keys(next).length) return;
    setSaving(true);
    try {
      const body = { matchText: matchText.trim(), categoryId, applyToExisting };
      const saved = rule ? await api.categoryRules.update(rule.id, body) : await api.categoryRules.create(body);
      await invalidate();
      const applied = saved.appliedCount ?? 0;
      onDone(
        `${rule ? 'Saved' : 'Added'} “${saved.matchText}” → ${saved.categoryName}.` +
          (applyToExisting ? (applied > 0 ? ` ${applied} uncategorized transaction${applied === 1 ? '' : 's'} now have this category.` : ' No uncategorized transactions matched.') : ''),
      );
      if (!rule) {
        setMatchText('');
        setCategoryId('');
      }
    } catch (err) {
      const message = applyApiError(err);
      setErrors({ form: message });
    } finally {
      setSaving(false);
    }
  };

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4">
      {errors.form && <Alert tone="error">{errors.form}</Alert>}
      <Field label="When the description contains" error={errors.matchText} hint="Not case-sensitive. Store numbers don’t matter: “sobeys” matches “SOBEYS #432”.">
        <Input value={matchText} maxLength={100} onChange={(e) => setMatchText(e.target.value)} autoComplete="off" />
      </Field>
      <Field label="Use the category" error={errors.categoryId} hint="Spending categories apply to money out; income categories to money in.">
        <CategorySelect categories={categories} kinds={['EXPENSE', 'INCOME']} current={categoryId} emptyLabel="Choose a category" value={categoryId} onChange={(e) => setCategoryId(e.target.value)} />
      </Field>
      <Checkbox
        label="Also categorize matching transactions that don’t have a category yet"
        checked={applyToExisting}
        onChange={(e) => setApplyToExisting(e.target.checked)}
      />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" loading={saving}>{rule ? 'Save rule' : 'Add rule'}</Button>
        {onCancel && <Button type="button" variant="ghost" onClick={onCancel}>Cancel</Button>}
      </div>
    </form>
  );
}
