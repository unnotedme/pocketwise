'use client';

import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';

/** Downloads everything Pocketwise holds about you as one JSON file. */
export function DataExport() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);

  const download = async () => {
    setBusy(true);
    setError(null);
    setDone(false);
    try {
      const json = await api.users.exportData();
      const url = URL.createObjectURL(new Blob([json], { type: 'application/json' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `pocketwise-export-${new Date().toISOString().slice(0, 10)}.json`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      setDone(true);
    } catch (e) {
      setError(applyApiError(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="flex flex-col items-start gap-3">
      {error && <Alert tone="error">{error}</Alert>}
      {done && <p role="status" className="text-sm">Your file has downloaded. It contains your financial records, so keep it somewhere safe.</p>}
      <Button variant="outline" onClick={() => void download()} loading={busy}>Download my data</Button>
    </div>
  );
}
