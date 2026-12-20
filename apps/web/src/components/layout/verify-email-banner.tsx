'use client';

import { useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import { applyApiError } from '@/lib/form-errors';

export function VerifyEmailBanner({ email }: { email: string }) {
  const [state, setState] = useState<'idle' | 'sending' | 'sent' | 'error'>('idle');
  const [message, setMessage] = useState('');
  return (
    <Alert tone="info" title="Please confirm your email" className="mb-6">
      <p>
        We sent a link to <strong>{email}</strong>. Confirming lets you invite household members and keeps your account
        recoverable.
      </p>
      <div className="mt-2">
        {state === 'sent' ? (
          <span role="status">A new link is on its way.</span>
        ) : (
          <Button
            variant="link"
            className="h-auto px-0"
            loading={state === 'sending'}
            onClick={async () => {
              setState('sending');
              try {
                await api.auth.resendVerification();
                setState('sent');
              } catch (e) {
                setMessage(applyApiError(e));
                setState('error');
              }
            }}
          >
            Send a new link
          </Button>
        )}
        {state === 'error' && <p className="text-danger-strong">{message}</p>}
      </div>
    </Alert>
  );
}
