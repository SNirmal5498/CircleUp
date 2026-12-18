export type Role = 'ROLE_USER' | 'ROLE_ADMIN' | (string & {});

export type AuthStatus = 'loading' | 'authenticated' | 'unauthenticated';

export interface AuthUser {
  id: string;
  email: string;
  roles: Role[];
}

export interface AuthSession {
  user: AuthUser;
  accessToken: string;
}

export interface AuthContextValue {
  status: AuthStatus;
  user: AuthUser | null;
  isAuthenticated: boolean;
  hasRole: (role: Role) => boolean;
  setSession: (session: AuthSession) => void;
  clearSession: () => void;
}
