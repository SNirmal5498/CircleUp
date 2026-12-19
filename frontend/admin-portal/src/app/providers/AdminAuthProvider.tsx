import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { adminAuthApi } from '../../features/auth/api/adminAuthApi';
import {
  registerRefreshHandler,
  registerUnauthorizedHandler,
} from '../../shared/api/httpClient';
import { adminTokenStorage } from '../../shared/auth/tokenStorage';
import type {
  AdminAuthContextValue,
  AuthSession,
  AuthStatus,
  AuthUser,
  Role,
} from '../../shared/types/auth';
import { AdminAuthContext } from './adminAuthContext';

interface AdminAuthProviderProps {
  children: ReactNode;
  initialSession?: AuthSession | null;
  initialStatus?: AuthStatus;
  /**
   * When true, calls POST /api/auth/refresh on mount to restore an HttpOnly cookie session
   * and verifies ROLE_ADMIN before accepting it.
   */
  bootstrapSession?: boolean;
}

export function AdminAuthProvider({
  children,
  initialSession = null,
  initialStatus,
  bootstrapSession = false,
}: AdminAuthProviderProps) {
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
      adminTokenStorage.setAccessToken(initialSession.accessToken);
    }
  }, [initialSession]);

  const setSession = useCallback((session: AuthSession) => {
    adminTokenStorage.setAccessToken(session.accessToken);
    setUser(session.user);
    setStatus('authenticated');
  }, []);

  const clearSession = useCallback(() => {
    adminTokenStorage.clearAccessToken();
    setUser(null);
    setStatus('unauthenticated');
  }, []);

  const logout = useCallback(async () => {
    try {
      await adminAuthApi.logout();
    } catch {
      // Always clear local session even if server revocation fails transiently.
    } finally {
      clearSession();
    }
  }, [clearSession]);

  const refreshSession = useCallback(async (): Promise<string | null> => {
    try {
      const response = await adminAuthApi.refresh();
      if (!response.user.roles.includes('ROLE_ADMIN')) {
        void adminAuthApi.logout().catch(() => undefined);
        return null;
      }
      setSession({
        accessToken: response.accessToken,
        user: response.user,
      });
      return response.accessToken;
    } catch {
      return null;
    }
  }, [setSession]);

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
    void adminAuthApi
      .refresh()
      .then((response) => {
        if (cancelled) {
          return;
        }
        if (!response.user.roles.includes('ROLE_ADMIN')) {
          void adminAuthApi.logout().catch(() => undefined);
          clearSession();
          return;
        }
        setSession({
          accessToken: response.accessToken,
          user: response.user,
        });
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

  const value = useMemo<AdminAuthContextValue>(
    () => ({
      status,
      user,
      isAuthenticated: status === 'authenticated' && user !== null,
      isAdmin: status === 'authenticated' && (user?.roles.includes('ROLE_ADMIN') ?? false),
      hasRole,
      setSession,
      clearSession,
      logout,
    }),
    [status, user, hasRole, setSession, clearSession, logout],
  );

  return <AdminAuthContext.Provider value={value}>{children}</AdminAuthContext.Provider>;
}
