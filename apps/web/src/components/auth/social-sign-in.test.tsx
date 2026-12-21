import type { AuthProviders } from '@pocketwise/types';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { SocialSignIn } from './social-sign-in';

const providers = vi.fn<() => Promise<AuthProviders>>();
const social = vi.fn();
const setUser = vi.fn();
vi.mock('@/lib/api', () => ({ api: { auth: { providers: () => providers(), social: (...a: unknown[]) => social(...a) } } }));
vi.mock('@/lib/auth-context', () => ({ useAuth: () => ({ setUser }) }));
vi.mock('next/link', () => ({ default: ({ children, href }: { children: ReactNode; href: string }) => <a href={href}>{children}</a> }));
vi.mock('@/lib/social-sign-in', async (orig) => ({
  ...(await orig<typeof import('@/lib/social-sign-in')>()),
  loadScript: vi.fn(async () => undefined),
}));

const user = { id: 'u1', onboardingCompleted: false, hasPassword: false };

function wrap(ui: ReactNode) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={qc}>{ui}</QueryClientProvider>);
}

beforeEach(() => {
  providers.mockReset();
  social.mockReset().mockResolvedValue({ user });
  setUser.mockReset();
  delete window.google;
  delete window.AppleID;
});

describe('SocialSignIn', () => {
  it('shows nothing when no provider is configured', async () => {
    providers.mockResolvedValue({ google: { enabled: false, clientId: null }, apple: { enabled: false, clientId: null } });
    const { container } = wrap(<SocialSignIn onSuccess={vi.fn()} />);
    await waitFor(() => expect(providers).toHaveBeenCalled());
    expect(container).toBeEmptyDOMElement();
  });

  it('Google: passes the ID token and the same nonce it gave Google', async () => {
    let config: { nonce: string; callback: (r: { credential: string }) => void } | undefined;
    window.google = { accounts: { id: { initialize: (c) => { config = c; }, renderButton: vi.fn() } } };
    providers.mockResolvedValue({ google: { enabled: true, clientId: 'web.apps.googleusercontent.com' }, apple: { enabled: false, clientId: null } });
    const onSuccess = vi.fn();
    wrap(<SocialSignIn onSuccess={onSuccess} />);
    await waitFor(() => expect(config).toBeDefined());
    expect(config!.nonce).toMatch(/^[A-Za-z0-9_-]{43}$/);
    config!.callback({ credential: 'GOOGLE.ID.TOKEN' });
    await waitFor(() => expect(onSuccess).toHaveBeenCalledWith(user));
    expect(social).toHaveBeenCalledWith('google', expect.objectContaining({ idToken: 'GOOGLE.ID.TOKEN', nonce: config!.nonce, acceptTerms: true }));
    expect(setUser).toHaveBeenCalledWith(user);
    expect(screen.getByRole('link', { name: 'Terms' })).toHaveAttribute('href', '/legal/terms');
  });

  it('Apple: sends the name Apple shares only the first time, and explains failures', async () => {
    const init = vi.fn();
    window.AppleID = {
      auth: { init, signIn: async () => ({ authorization: { id_token: 'APPLE.ID.TOKEN' }, user: { name: { firstName: 'Sam', lastName: 'Lee' } } }) },
    };
    providers.mockResolvedValue({ google: { enabled: false, clientId: null }, apple: { enabled: true, clientId: 'com.pocketwise.web' } });
    social.mockRejectedValueOnce(new Error('That sign-in didn’t work. Please try again.'));
    wrap(<SocialSignIn onSuccess={vi.fn()} />);
    await userEvent.click(await screen.findByRole('button', { name: 'Continue with Apple' }));
    expect(init).toHaveBeenCalledWith(expect.objectContaining({ clientId: 'com.pocketwise.web', usePopup: true, scope: 'name email' }));
    expect(social).toHaveBeenCalledWith('apple', expect.objectContaining({ idToken: 'APPLE.ID.TOKEN', displayName: 'Sam Lee' }));
    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });
});
