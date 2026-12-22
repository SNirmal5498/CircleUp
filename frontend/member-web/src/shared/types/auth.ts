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

export interface RegisterRequest {
  email: string;
  password: string;
  fullName?: string;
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
  emailVerified?: boolean;
}

export interface AuthContextValue {
  status: AuthStatus;
  user: AuthUser | null;
  isAuthenticated: boolean;
  hasRole: (role: Role) => boolean;
  setSession: (session: AuthSession) => void;
  clearSession: () => void;
  logout: () => Promise<void>;
}
