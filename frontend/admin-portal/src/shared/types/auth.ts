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

export interface LoginRequest {
  email: string;
  password: string;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInSeconds: number;
  user: AuthUser;
}

/**
 * Response from GET /api/auth/me (derived from verified JWT SecurityContext).
 */
export interface CurrentUserResponse {
  id: string;
  roles: Role[];
}

export interface AdminAuthContextValue {
  status: AuthStatus;
  user: AuthUser | null;
  isAuthenticated: boolean;
  isAdmin: boolean;
  hasRole: (role: Role) => boolean;
  setSession: (session: AuthSession) => void;
  clearSession: () => void;
  logout: () => Promise<void>;
}
