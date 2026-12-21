/**
 * Browser helpers for Sign in with Google (Google Identity Services) and Sign in with Apple (Apple JS). Both return a
 * signed ID token that the API verifies; nothing here is trusted on its own. Scripts load only when the server says
 * the provider is configured.
 */

declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize: (config: { client_id: string; nonce: string; callback: (r: { credential: string }) => void; ux_mode?: 'popup' }) => void;
          renderButton: (el: HTMLElement, options: Record<string, string | number>) => void;
        };
      };
    };
    AppleID?: {
      auth: {
        init: (config: { clientId: string; scope: string; redirectURI: string; usePopup: boolean; nonce: string }) => void;
        signIn: () => Promise<{
          authorization: { id_token: string };
          user?: { name?: { firstName?: string; lastName?: string } };
        }>;
      };
    };
  }
}

export const GOOGLE_SCRIPT = 'https://accounts.google.com/gsi/client';
export const APPLE_SCRIPT = 'https://appleid.cdn-apple.com/appleauth/static/jsapi/appleid/1/en_US/appleid.auth.js';

const loading = new Map<string, Promise<void>>();

export function loadScript(src: string): Promise<void> {
  const existing = loading.get(src);
  if (existing) return existing;
  const p = new Promise<void>((resolve, reject) => {
    const el = document.createElement('script');
    el.src = src;
    el.async = true;
    el.onload = () => resolve();
    el.onerror = () => {
      loading.delete(src);
      reject(new Error(`Couldn't load ${new URL(src).host}`));
    };
    document.head.appendChild(el);
  });
  loading.set(src, p);
  return p;
}

/** 32 random bytes, base64url: binds the ID token to this one sign-in attempt. */
export function randomNonce(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function appleDisplayName(user?: { name?: { firstName?: string; lastName?: string } }): string | undefined {
  const name = [user?.name?.firstName, user?.name?.lastName].filter(Boolean).join(' ').trim();
  return name || undefined;
}
