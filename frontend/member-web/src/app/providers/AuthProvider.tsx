import { useCallback, useMemo, useState, type ReactNode } from 'react';
import { tokenStorage } from '../../shared/auth/tokenStorage';
import type { AuthContextValue, AuthSession, AuthStatus, AuthUser, Role } from '../../shared/types/auth';
import { AuthContext } from './authContext';

interface AuthProviderProps {
  children: ReactNode;
  initialSession?: AuthSession | null;
  initialStatus?: AuthStatus;
}

export function AuthProvider({
  children,
  initialSession = null,
  initialStatus,
}: AuthProviderProps) {
  const [user, setUser] = useState<AuthUser | null>(initialSession?.user ?? null);
  const [status, setStatus] = useState<AuthStatus>(() => {
    if (initialStatus) {
      return initialStatus;
    }
    if (initialSession) {
      tokenStorage.setAccessToken(initialSession.accessToken);
      return 'authenticated';
    }
    return 'unauthenticated';
  });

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
    }),
    [status, user, hasRole, setSession, clearSession],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
