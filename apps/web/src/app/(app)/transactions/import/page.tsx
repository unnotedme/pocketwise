'use client';

import {
  formatDate,
  type CsvLayout,
  type DateOrder,
  type ImportPreview,
  type ImportPreviewRow,
  type StatementImport,
} from '@pocketwise/types';
import { ArrowLeft, FileUp, Undo2 } from 'lucide-react';
import Link from 'next/link';
import { useState, type FormEvent } from 'react';
import { Amount } from '@/components/finance/amount';
import { AccountSelect, CategorySelect } from '@/components/finance/pickers';
import { Alert } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Checkbox } from '@/components/ui/checkbox';
import { Field } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { PageHeader } from '@/components/ui/page-header';
import { Select } from '@/components/ui/select';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';
import { useLocale, useLocalDateOf } from '@/lib/format';
import { useAccounts, useCategories, useImports, useInvalidateFinance } from '@/lib/queries';

const PAGE = 100;

const STATUS_TEXT: Record<ImportPreviewRow['status'], string> = {
  NEW: 'New',
  ALREADY_IMPORTED: 'Already imported',
  POSSIBLE_DUPLICATE: 'Possible duplicate',
  ERROR: 'Can’t read',
};

export default function ImportPage() {
  const locale = useLocale();
  const localDateOf = useLocalDateOf();
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const imports = useImports();
  const invalidate = useInvalidateFinance();
  // Bank-connected accounts already sync; importing into them would double up.
  const manual = accounts.filter((a) => !a.archived && !a.connectionId);

  const [accountId, setAccountId] = useState('');
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [layout, setLayout] = useState<CsvLayout | null>(null);
  const [selected, setSelected] = useState<Record<number, boolean>>({});
  const [chosen, setChosen] = useState<Record<number, string>>({});
  const [shown, setShown] = useState(PAGE);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<'preview' | 'import' | null>(null);
  const [done, setDone] = useState<StatementImport | null>(null);
  // Changing the key clears the native file input after an import.
  const [fileKey, setFileKey] = useState(0);

  const account = accountId || manual[0]?.id || '';

  const runPreview = async (override: CsvLayout | null) => {
    if (!file || !account) {
      setError(!account ? 'Add an account that isn’t bank-connected first.' : 'Choose your statement file.');
      return;
    }
    setError(null);
    setDone(null);
    setBusy('preview');
    try {
      const p = await api.imports.preview(account, file, file.name, override);
      setPreview(p);
      setLayout(p.layout);
      setSelected(Object.fromEntries(p.rows.map((r) => [r.line, r.status === 'NEW'])));
      setChosen(Object.fromEntries(p.rows.map((r) => [r.line, r.suggestedCategoryId ?? ''])));
      setShown(PAGE);
    } catch (e) {
      setPreview(null);
      setError(applyApiError(e));
    } finally {
      setBusy(null);
    }
  };

  const importable = (r: ImportPreviewRow) => r.status === 'NEW' || r.status === 'POSSIBLE_DUPLICATE';
  const picked = preview?.rows.filter((r) => importable(r) && selected[r.line]) ?? [];

  const runImport = async () => {
    if (!preview || picked.length === 0) return;
    setError(null);
    setBusy('import');
    try {
      const result = await api.imports.create({
        accountId: account,
        fileName: preview.fileName,
        format: preview.format,
        rows: picked.map((r) => ({
          date: r.date!,
          description: r.description!,
          amount: r.amount!,
          direction: r.direction!,
          categoryId: chosen[r.line] || null,
          fingerprint: r.fingerprint!,
        })),
      });
      setDone(result);
      setPreview(null);
      setFile(null);
      setFileKey((k) => k + 1);
      await invalidate();
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(null);
    }
  };

  const undo = async (id: string) => {
    setError(null);
    try {
      await api.imports.undo(id);
      if (done?.id === id) setDone(null);
      await invalidate();
    } catch (e) {
      setError(applyApiError(e));
    }
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    void runPreview(null);
  };

  return (
    <>
      <Link href="/transactions" className="mb-2 inline-flex min-h-11 items-center gap-1 text-sm text-primary">
        <ArrowLeft className="h-4 w-4" aria-hidden /> Transactions
      </Link>
      <PageHeader
        title="Import a bank statement"
        description="Bring in your history from a CSV, OFX or QFX file you download from online banking. Nothing is saved until you check the list and press Import."
      />

      <div aria-live="polite">
        {error && <Alert tone="error" className="mb-4">{error}</Alert>}
        {done && (
          <Alert tone="success" className="mb-4">
            <span>
              Imported {done.importedCount} transaction{done.importedCount === 1 ? '' : 's'} into {done.accountName}
              {done.skippedCount > 0 && ` (${done.skippedCount} skipped because they were already there)`}.{' '}
            </span>
            <Button size="sm" variant="ghost" onClick={() => undo(done.id)}>
              <Undo2 className="h-4 w-4" aria-hidden /> Undo this import
            </Button>
          </Alert>
        )}
      </div>

      <Card className="mb-6">
        <CardHeader>
          <CardTitle>1. Choose the account and file</CardTitle>
          <CardDescription>
            Most banks offer “Download transactions” as CSV, or as Quicken / Money (QFX / OFX). Up to 2 MB.
          </CardDescription>
        </CardHeader>
        {accounts.length > 0 && manual.length === 0 ? (
          <Alert>All your accounts are bank-connected, so their transactions arrive by syncing. <Link href="/accounts" className="text-primary underline underline-offset-4">Add an account</Link> to import into.</Alert>
        ) : (
          <form onSubmit={submit} noValidate className="grid gap-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
            <Field label="Import into">
              <AccountSelect accounts={manual} emptyLabel={null} value={account} onChange={(e) => { setAccountId(e.target.value); setPreview(null); }} />
            </Field>
            <Field label="Statement file">
              <Input
                key={fileKey}
                type="file"
                accept=".csv,.ofx,.qfx,.txt,text/csv"
                onChange={(e) => { setFile(e.target.files?.[0] ?? null); setPreview(null); setDone(null); }}
              />
            </Field>
            <Button type="submit" loading={busy === 'preview'}><FileUp className="h-4 w-4" aria-hidden /> Preview</Button>
          </form>
        )}
      </Card>

      {preview && (
        <>
          {preview.format === 'CSV' && layout && (
            <LayoutCard preview={preview} layout={layout} onChange={setLayout} busy={busy === 'preview'} onApply={() => runPreview(layout)} />
          )}

          <Card className="mb-6">
            <CardHeader>
              <CardTitle>{preview.format === 'CSV' ? '3' : '2'}. Check the transactions</CardTitle>
              <CardDescription>
                {preview.counts.total} line{preview.counts.total === 1 ? '' : 's'} read: {preview.counts.newRows} new
                {preview.counts.possibleDuplicates > 0 && `, ${preview.counts.possibleDuplicates} that might already be in Pocketwise (left unticked)`}
                {preview.counts.alreadyImported > 0 && `, ${preview.counts.alreadyImported} imported before`}
                {preview.counts.errors > 0 && `, ${preview.counts.errors} we couldn’t read`}.
              </CardDescription>
            </CardHeader>
            {preview.warnings.map((w) => <Alert key={w} className="mb-3">{w}</Alert>)}
            <div className="-mx-6 overflow-x-auto">
              <table className="w-full min-w-[640px] text-sm">
                <caption className="sr-only">Transactions in {preview.fileName}</caption>
                <thead className="text-left text-text-secondary">
                  <tr className="border-b border-border">
                    <th scope="col" className="px-6 py-2 font-medium">Import</th>
                    <th scope="col" className="px-2 py-2 font-medium">Date</th>
                    <th scope="col" className="px-2 py-2 font-medium">Description</th>
                    <th scope="col" className="px-2 py-2 text-right font-medium">Amount</th>
                    <th scope="col" className="px-2 py-2 font-medium">Category</th>
                    <th scope="col" className="px-6 py-2 font-medium">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {preview.rows.slice(0, shown).map((r) => (
                    <tr key={r.line} className={importable(r) ? '' : 'text-text-secondary'}>
                      <td className="px-6 py-1">
                        <Checkbox
                          label={<span className="sr-only">Import line {r.line}{r.description ? `, ${r.description}` : ''}</span>}
                          disabled={!importable(r)}
                          checked={importable(r) && !!selected[r.line]}
                          onChange={(e) => setSelected((s) => ({ ...s, [r.line]: e.target.checked }))}
                        />
                      </td>
                      <td className="whitespace-nowrap px-2 py-1">{r.date ? formatDate(r.date, locale, { month: 'short', day: 'numeric', year: 'numeric' }) : '—'}</td>
                      <td className="max-w-[18rem] truncate px-2 py-1" title={r.description ?? undefined}>{r.description ?? '—'}</td>
                      <td className="px-2 py-1 text-right">
                        {r.amount && r.direction ? <Amount value={r.amount} currency={preview.accountCurrency} direction={r.direction} /> : '—'}
                      </td>
                      <td className="px-2 py-1">
                        {importable(r) && r.direction ? (
                          <CategorySelect
                            aria-label={`Category for line ${r.line}`}
                            className="min-w-40"
                            categories={categories}
                            kinds={r.direction === 'DEBIT' ? ['EXPENSE'] : ['INCOME', 'EXPENSE']}
                            current={chosen[r.line]}
                            value={chosen[r.line] ?? ''}
                            onChange={(e) => setChosen((c) => ({ ...c, [r.line]: e.target.value }))}
                          />
                        ) : null}
                      </td>
                      <td className="px-6 py-1">
                        <Badge className={r.status === 'NEW' ? undefined : 'border border-border bg-background text-text-secondary'}>{STATUS_TEXT[r.status]}</Badge>
                        {r.message && <p className="mt-0.5 text-xs text-text-secondary">{r.message}</p>}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {preview.rows.length > shown && (
              <div className="mt-3 flex flex-wrap items-center gap-3 text-sm text-text-secondary">
                Showing {shown} of {preview.rows.length}. Ticked lines you haven’t scrolled to are imported too.
                <Button size="sm" variant="ghost" onClick={() => setShown((n) => n + PAGE)}>Show {Math.min(PAGE, preview.rows.length - shown)} more</Button>
              </div>
            )}
            <div className="mt-4 flex flex-wrap items-center gap-3">
              <Button onClick={runImport} loading={busy === 'import'} disabled={picked.length === 0}>
                Import {picked.length} transaction{picked.length === 1 ? '' : 's'}
              </Button>
              <span className="text-sm text-text-secondary">You can undo an import afterwards.</span>
            </div>
          </Card>
        </>
      )}

      {imports.data && imports.data.length > 0 && (
        <section aria-labelledby="past-imports">
          <h2 id="past-imports" className="mb-3 text-lg">Recent imports</h2>
          <Card className="p-0">
            <ul className="divide-y divide-border">
              {imports.data.map((i) => (
                <li key={i.id} className="flex flex-col gap-2 px-4 py-3 sm:flex-row sm:items-center sm:justify-between">
                  <div className="min-w-0">
                    <p className="truncate font-medium">{i.fileName}</p>
                    <p className="text-sm text-text-secondary">
                      {formatDate(localDateOf(i.createdAt), locale, { month: 'short', day: 'numeric', year: 'numeric' })} · {i.accountName} · {i.importedCount} imported
                      {i.undoneAt && ' · undone'}
                    </p>
                  </div>
                  {!i.undoneAt && (
                    <Button size="sm" variant="ghost" onClick={() => undo(i.id)} aria-label={`Undo the import of ${i.fileName}`}>
                      <Undo2 className="h-4 w-4" aria-hidden /> Undo
                    </Button>
                  )}
                </li>
              ))}
            </ul>
          </Card>
        </section>
      )}
    </>
  );
}

function LayoutCard({
  preview,
  layout,
  onChange,
  onApply,
  busy,
}: {
  preview: ImportPreview;
  layout: CsvLayout;
  onChange: (l: CsvLayout) => void;
  onApply: () => void;
  busy: boolean;
}) {
  const width = Math.max(layout.columns?.length ?? 0, ...preview.sample.map((r) => r.length));
  const names = Array.from({ length: width }, (_, i) => {
    const header = layout.hasHeader ? layout.columns?.[i] : undefined;
    const example = preview.sample.find((r) => r[i])?.[i];
    return `${header || `Column ${i + 1}`}${example ? ` (e.g. ${example.slice(0, 24)})` : ''}`;
  });
  const split = layout.debitColumn != null || layout.creditColumn != null;
  const set = (patch: Partial<CsvLayout>) => onChange({ ...layout, ...patch });
  const num = (v: string) => (v === '' ? null : Number(v));
  const columnSelect = (value: number | null | undefined, onPick: (v: number | null) => void, label: string, optional = false) => (
    <Field label={label}>
      <Select value={value ?? ''} onChange={(e) => onPick(num(e.target.value))}>
        {optional && <option value="">None</option>}
        {names.map((n, i) => <option key={i} value={i}>{n}</option>)}
      </Select>
    </Field>
  );

  return (
    <Card className="mb-6">
      <CardHeader>
        <CardTitle>2. Check how the file was read</CardTitle>
        <CardDescription>We guessed the columns. If dates, descriptions or amounts look wrong below, adjust them here.</CardDescription>
      </CardHeader>
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
        {columnSelect(layout.dateColumn, (v) => set({ dateColumn: v }), 'Date column')}
        {columnSelect(layout.descriptionColumns?.[0], (v) => set({ descriptionColumns: v == null ? [] : [v] }), 'Description column')}
        <Field label="Dates are written">
          <Select value={layout.dateOrder ?? 'YMD'} onChange={(e) => set({ dateOrder: e.target.value as DateOrder })}>
            <option value="YMD">Year first (2026-12-01)</option>
            <option value="MDY">Month first (12/01/2026)</option>
            <option value="DMY">Day first (01/12/2026)</option>
          </Select>
        </Field>
        <Field label="Amounts are in">
          <Select
            value={split ? 'split' : 'one'}
            onChange={(e) =>
              e.target.value === 'split'
                ? set({ amountColumn: null, debitColumn: layout.amountColumn ?? 0, creditColumn: null })
                : set({ amountColumn: layout.debitColumn ?? layout.creditColumn ?? 0, debitColumn: null, creditColumn: null })
            }
          >
            <option value="one">One column (money out is negative)</option>
            <option value="split">Separate money out and money in columns</option>
          </Select>
        </Field>
        {split ? (
          <>
            {columnSelect(layout.debitColumn, (v) => set({ debitColumn: v }), 'Money out column', true)}
            {columnSelect(layout.creditColumn, (v) => set({ creditColumn: v }), 'Money in column', true)}
          </>
        ) : (
          columnSelect(layout.amountColumn, (v) => set({ amountColumn: v }), 'Amount column')
        )}
      </div>
      <div className="mt-4 flex flex-col gap-3">
        <Checkbox label="The first row is column names" checked={!!layout.hasHeader} onChange={(e) => set({ hasHeader: e.target.checked })} />
        {!split && (
          <Checkbox
            label="Negative amounts are money in"
            hint="Some credit card files show purchases as positive and payments as negative."
            checked={!!layout.negativeIsMoneyIn}
            onChange={(e) => set({ negativeIsMoneyIn: e.target.checked })}
          />
        )}
        <div><Button variant="secondary" onClick={onApply} loading={busy}>Update preview</Button></div>
      </div>
    </Card>
  );
}
