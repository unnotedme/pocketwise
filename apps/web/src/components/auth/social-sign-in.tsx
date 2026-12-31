'use client';

import type { SocialProvider, User } from '@pocketwise/types';
import { deviceTimezone } from '@pocketwise/validation';
import { useQuery } from '@tanstack/react-query';
import Link from 'next/link';
import { useEffect, useRef, useState } from 'react';
import { Alert } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth-context';
import { applyApiError } from '@/lib/form-errors';
import { APPLE_SCRIPT, GOOGLE_SCRIPT, appleDisplayName, loadScript, randomNonce } from '@/lib/social-sign-in';

/** "Continue with Google / Apple". Renders nothing unless the server has the provider configured. */
export function SocialSignIn({ onSuccess }: { onSuccess: (user: User) => void }) {
  const { data } = useQuery({ queryKey: ['auth', 'providers'], queryFn: () => api.auth.providers(), staleTime: 5 * 60_000 });
  const { setUser } = useAuth();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const googleRef = useRef<HTMLDivElement>(null);
  const googleClientId = data?.google.enabled ? data.google.clientId : null;
  const appleClientId = data?.apple.enabled ? data.apple.clientId : null;

  const complete = async (provider: SocialProvider, idToken: string, nonce: string, displayName?: string) => {
    setBusy(true);
    setError(null);
    try {
      const res = await api.auth.social(provider, {
        idToken,
        nonce,
        acceptTerms: true,
        displayName,
        timezone: deviceTimezone(),
      });
      setUser(res.user);
      onSuccess(res.user);
    } catch (e) {
      setError(applyApiError(e));
      setBusy(false);
    }
  };
  const completeRef = useRef(complete);
  useEffect(() => {
    completeRef.current = complete;
  });

  useEffect(() => {
    if (!googleClientId || !googleRef.current) return;
    let cancelled = false;
    const nonce = randomNonce();
    loadScript(GOOGLE_SCRIPT)
      .then(() => {
        if (cancelled || !window.google || !googleRef.current) return;
        window.google.accounts.id.initialize({
          client_id: googleClientId,
          nonce,
          ux_mode: 'popup',
          callback: (r) => void completeRef.current('google', r.credential, nonce),
        });
        window.google.accounts.id.renderButton(googleRef.current, {
          theme: 'outline', size: 'large', text: 'continue_with', shape: 'rectangular', width: Math.min(400, googleRef.current.offsetWidth || 320),
        });
      })
      .catch(() => !cancelled && setError('Google sign-in couldn’t load. You can still use your email and password.'));
    return () => {
      cancelled = true;
    };
  }, [googleClientId]);

  const apple = async () => {
    if (!appleClientId) return;
    setError(null);
    try {
      await loadScript(APPLE_SCRIPT);
      const nonce = randomNonce();
      window.AppleID!.auth.init({ clientId: appleClientId, scope: 'name email', redirectURI: `${window.location.origin}/login`, usePopup: true, nonce });
      const r = await window.AppleID!.auth.signIn();
      await complete('apple', r.authorization.id_token, nonce, appleDisplayName(r.user));
    } catch (e) {
      // Closing the Apple popup is not an error worth showing.
      if (e && typeof e === 'object' && 'error' in e && (e as { error: string }).error === 'popup_closed_by_user') return;
      setError(e instanceof Error ? e.message : 'Apple sign-in didn’t finish. Please try again.');
    }
  };

  if (!googleClientId && !appleClientId) return null;
  return (
    <div className="mb-6 flex flex-col gap-3">
      {error && <Alert tone="error">{error}</Alert>}
      {googleClientId && <div ref={googleRef} className="min-h-11" aria-busy={busy} />}
      {appleClientId && (
        <Button type="button" variant="outline" className="h-10 w-full pointer-coarse:h-11" onClick={() => void apple()} loading={busy}>
          <svg aria-hidden viewBox="0 0 16 16" className="h-4 w-4" fill="currentColor"><path d="M11.2 8.5c0-1.6 1.3-2.4 1.4-2.4-.8-1.1-2-1.3-2.4-1.3-1-.1-2 .6-2.5.6s-1.3-.6-2.2-.6C4.4 4.8 3.3 5.5 2.7 6.6 1.5 8.7 2.4 11.8 3.6 13.5c.6.8 1.2 1.7 2.1 1.7s1.2-.6 2.2-.6 1.3.6 2.2.5c.9 0 1.5-.8 2-1.7.6-.9.9-1.8.9-1.9 0 0-1.8-.7-1.8-3zM9.6 3.6c.5-.6.8-1.4.7-2.2-.7 0-1.5.5-2 1.1-.4.5-.8 1.3-.7 2.1.8.1 1.5-.4 2-1z" /></svg>
          Continue with Apple
        </Button>
      )}
      <p className="text-xs text-text-secondary">
        Continuing with Google or Apple creates an account if you don’t have one, and means you agree to the{' '}
        <Link href="/legal/terms" className="text-primary underline">Terms</Link> and{' '}
        <Link href="/legal/privacy" className="text-primary underline">Privacy Policy</Link>.
      </p>
      <div className="flex items-center gap-3 text-sm text-text-secondary" aria-hidden>
        <span className="h-px flex-1 bg-border" />or<span className="h-px flex-1 bg-border" />
      </div>
    </div>
  );
}
