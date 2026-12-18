import { useCallback, useMemo, useState, type ReactNode } from 'react';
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
}

export function AdminAuthProvider({
  children,
  initialSession = null,
  initialStatus,
}: AdminAuthProviderProps) {
  const [user, setUser] = useState<AuthUser | null>(initialSession?.user ?? null);
  const [status, setStatus] = useState<AuthStatus>(() => {
    if (initialStatus) {
      return initialStatus;
    }
    if (initialSession) {
      adminTokenStorage.setAccessToken(initialSession.accessToken);
      return 'authenticated';
    }
    return 'unauthenticated';
  });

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
    }),
    [status, user, hasRole, setSession, clearSession],
  );

  return <AdminAuthContext.Provider value={value}>{children}</AdminAuthContext.Provider>;
}
