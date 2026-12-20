'use client';

import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { Suspense, useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Spinner } from '@/components/ui/spinner';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { applyApiError } from '@/lib/form-errors';

function VerifyContent() {
  const token = useSearchParams().get('token');
  const { status: authStatus, refreshUser } = useAuth();
  const [state, setState] = useState<'pending' | 'done' | 'error'>(token ? 'pending' : 'error');
  const [message, setMessage] = useState<string>('This link is incomplete. Open it from your email again.');
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true; // verification tokens are single-use; avoid double-submit in StrictMode
    api.auth
      .verifyEmail(token)
      .then(() => setState('done'))
      .catch((e) => {
        setMessage(applyApiError(e));
        setState('error');
      });
  }, [token]);

  useEffect(() => {
    if (state === 'done' && authStatus === 'authenticated') void refreshUser();
  }, [state, authStatus, refreshUser]);

  return (
    <>
      <h1 className="mb-4 text-2xl">Confirm your email</h1>
      {state === 'pending' && <Spinner label="Confirming your email" />}
      {state === 'done' && (
        <Alert tone="success" title="Email confirmed">
          Thanks! <Link href={authStatus === 'authenticated' ? '/dashboard' : '/login'} className="underline">Continue to Pocketwise</Link>.
        </Alert>
      )}
      {state === 'error' && (
        <Alert tone="error" title="We couldn't confirm your email">
          {message} You can send a new link from Settings.
        </Alert>
      )}
    </>
  );
}

export default function VerifyEmailPage() {
  return (
    <Suspense>
      <VerifyContent />
    </Suspense>
  );
}
