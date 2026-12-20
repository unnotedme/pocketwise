'use client';

import type { LoginRequest, RegisterRequest, User } from '@pocketwise/types';
import { useQueryClient } from '@tanstack/react-query';
import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { api, onSessionExpired } from './api';

type Status = 'loading' | 'authenticated' | 'anonymous';

interface AuthContextValue {
  status: Status;
  user: User | null;
  login: (input: LoginRequest) => Promise<User>;
  register: (input: RegisterRequest) => Promise<User>;
  logout: () => Promise<void>;
  setUser: (user: User) => void;
  refreshUser: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUserState] = useState<User | null>(null);
  const [status, setStatus] = useState<Status>('loading');
  const queryClient = useQueryClient();

  const setUser = useCallback((u: User) => {
    setUserState(u);
    setStatus('authenticated');
  }, []);

  const clear = useCallback(() => {
    setUserState(null);
    setStatus('anonymous');
    queryClient.clear();
  }, [queryClient]);

  useEffect(() => {
    let cancelled = false;
    api.auth
      .restore()
      .then((u) => {
        if (cancelled) return;
        if (u) setUser(u);
        else setStatus('anonymous');
      })
      .catch(() => !cancelled && setStatus('anonymous'));
    const unsubscribe = onSessionExpired(clear);
    return () => {
      cancelled = true;
      unsubscribe();
    };
  }, [clear, setUser]);

  const value = useMemo<AuthContextValue>(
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
          await api.auth.logout();
        } finally {
          clear();
        }
      },
      refreshUser: async () => setUser(await api.users.me()),
    }),
    [status, user, setUser, clear],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>');
  return ctx;
}
