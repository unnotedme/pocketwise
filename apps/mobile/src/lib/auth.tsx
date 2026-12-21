import type { LoginRequest, RegisterRequest, User } from '@pocketwise/types';
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, onSessionExpired } from './api';
import { disablePushForSignOut } from './push';

type Status = 'loading' | 'authenticated' | 'anonymous';

interface AuthValue {
  status: Status;
  user: User | null;
  login: (input: LoginRequest) => Promise<User>;
  register: (input: RegisterRequest) => Promise<User>;
  logout: () => Promise<void>;
  setUser: (u: User) => void;
}

const AuthContext = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUserState] = useState<User | null>(null);
  const [status, setStatus] = useState<Status>('loading');

  const setUser = useCallback((u: User) => {
    setUserState(u);
    setStatus('authenticated');
  }, []);
  const clear = useCallback(() => {
    setUserState(null);
    setStatus('anonymous');
  }, []);

  useEffect(() => {
    api.auth.restore().then((u) => (u ? setUser(u) : clear())).catch(clear);
    return onSessionExpired(clear);
  }, [setUser, clear]);

  const value = useMemo<AuthValue>(
    () => ({
      status,
      user,
      setUser,
      login: async (input) => {
        const res = await api.auth.login(input);
        setUser(res.user);
        return res.user;
      },
      register: async (input) => {
        const res = await api.auth.register(input);
        setUser(res.user);
        return res.user;
      },
      logout: async () => {
        try {
          await disablePushForSignOut();
          await api.auth.logout();
        } finally {
          clear();
        }
      },
    }),
    [status, user, setUser, clear],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>');
  return ctx;
}
