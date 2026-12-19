import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { authApi } from '../../features/auth/api/authApi';
import {
  registerRefreshHandler,
  registerUnauthorizedHandler,
} from '../../shared/api/httpClient';
import { tokenStorage } from '../../shared/auth/tokenStorage';
import type {
  AuthContextValue,
  AuthSession,
  AuthStatus,
  AuthUser,
  Role,
} from '../../shared/types/auth';
import { AuthContext } from './authContext';

interface AuthProviderProps {
  children: ReactNode;
  initialSession?: AuthSession | null;
  initialStatus?: AuthStatus;
  /**
   * When true, calls POST /api/auth/refresh on mount to restore an HttpOnly cookie session.
   * Enabled in App.tsx; defaults to false so isolated unit tests remain synchronous unless opted in.
   */
  bootstrapSession?: boolean;
}

export function AuthProvider({
  children,
  initialSession = null,
  initialStatus,
  bootstrapSession = false,
}: AuthProviderProps) {
  const [user, setUser] = useState<AuthUser | null>(initialSession?.user ?? null);
  const [status, setStatus] = useState<AuthStatus>(() => {
    if (initialStatus) {
      return initialStatus;
    }
    if (initialSession) {
      return 'authenticated';
    }
    return bootstrapSession ? 'loading' : 'unauthenticated';
  });

  useEffect(() => {
    if (initialSession?.accessToken) {
      tokenStorage.setAccessToken(initialSession.accessToken);
    }
  }, [initialSession]);

  const setSession = useCallback((session: AuthSession) => {
    tokenStorage.setAccessToken(session.accessToken);
    setUser(session.user);
    setStatus('authenticated');
  }, []);

  const clearSession = useCallback(() => {
    tokenStorage.clearAccessToken();
    setUser(null);
    setStatus('unauthenticated');
  }, []);

  const refreshSession = useCallback(async (): Promise<string | null> => {
    try {
      const response = await authApi.refresh();
      setSession({
        accessToken: response.accessToken,
        user: response.user,
      });
      return response.accessToken;
    } catch {
      return null;
    }
  }, [setSession]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } catch {
      // Always clear local session even if the server revocation call fails transiently.
    } finally {
      clearSession();
    }
  }, [clearSession]);

  useEffect(() => {
    const unregisterUnauthorized = registerUnauthorizedHandler(clearSession);
    const unregisterRefresh = registerRefreshHandler(refreshSession);
    return () => {
      unregisterUnauthorized();
      unregisterRefresh();
    };
  }, [clearSession, refreshSession]);

  useEffect(() => {
    if (!bootstrapSession || initialSession || initialStatus) {
      return;
    }

    let cancelled = false;
    void authApi
      .refresh()
      .then((response) => {
        if (!cancelled) {
          setSession({
            accessToken: response.accessToken,
            user: response.user,
          });
        }
      })
      .catch(() => {
        if (!cancelled) {
          clearSession();
        }
      });

    return () => {
      cancelled = true;
    };
  }, [bootstrapSession, initialSession, initialStatus, setSession, clearSession]);

  const hasRole = useCallback(
    (role: Role) => {
      return user?.roles.includes(role) ?? false;
    },
    [user],
  );

  const value = useMemo<AuthContextValue>(
    () => ({
      status,
      user,
      isAuthenticated: status === 'authenticated' && user !== null,
      hasRole,
      setSession,
      clearSession,
      logout,
    }),
    [status, user, hasRole, setSession, clearSession, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
