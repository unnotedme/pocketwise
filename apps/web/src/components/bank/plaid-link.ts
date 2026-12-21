'use client';

/**
 * Loads Plaid Link (Plaid's hosted sign-in UI) on demand. The user's bank credentials go to Plaid inside
 * that UI; Pocketwise only receives a one-time public token, which the server exchanges.
 */
const SCRIPT_URL = 'https://cdn.plaid.com/link/v2/stable/link-initialize.js';

interface PlaidHandler {
  open: () => void;
  destroy: () => void;
}

interface PlaidGlobal {
  create: (config: {
    token: string;
    onSuccess: (publicToken: string) => void;
    onExit: (error: { display_message?: string | null } | null) => void;
  }) => PlaidHandler;
}

declare global {
  interface Window {
    Plaid?: PlaidGlobal;
  }
}

let loading: Promise<PlaidGlobal> | null = null;

function loadPlaid(): Promise<PlaidGlobal> {
  if (window.Plaid) return Promise.resolve(window.Plaid);
  loading ??= new Promise<PlaidGlobal>((resolve, reject) => {
    const script = document.createElement('script');
    script.src = SCRIPT_URL;
    script.async = true;
    script.onload = () => (window.Plaid ? resolve(window.Plaid) : reject(new Error('Plaid Link failed to load')));
    script.onerror = () => {
      loading = null;
      reject(new Error('Plaid Link failed to load'));
    };
    document.head.appendChild(script);
  });
  return loading;
}

/**
 * Opens Plaid Link with a link token. Resolves with the public token, or null if the user closed it.
 * Rejects with a user-facing message when Plaid reports an error.
 */
export async function openPlaidLink(linkToken: string): Promise<string | null> {
  const plaid = await loadPlaid();
  return new Promise((resolve, reject) => {
    const handler = plaid.create({
      token: linkToken,
      onSuccess: (publicToken) => {
        handler.destroy();
        resolve(publicToken);
      },
      onExit: (error) => {
        handler.destroy();
        if (error) reject(new Error(error.display_message || 'Your bank sign-in didn’t finish. Please try again.'));
        else resolve(null);
      },
    });
    handler.open();
  });
}
