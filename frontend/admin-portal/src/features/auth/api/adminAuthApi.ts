import { httpClient } from '../../../shared/api/httpClient';
import type {
  AuthResponse,
  CurrentUserResponse,
  LoginRequest,
} from '../../../shared/types/auth';

let inFlightRefresh: Promise<AuthResponse> | null = null;

/**
 * Admin Portal Auth Service client using existing backend contracts only:
 * - POST /api/auth/login
 * - POST /api/auth/refresh (single-flight)
 * - POST /api/auth/logout
 * - GET  /api/auth/me
 */
export const adminAuthApi = {
  async login(payload: LoginRequest): Promise<AuthResponse> {
    const { data } = await httpClient.post<AuthResponse>('/auth/login', payload, {
      skipAuthHandler: true,
    });
    return data;
  },

  async refresh(): Promise<AuthResponse> {
    if (!inFlightRefresh) {
      inFlightRefresh = httpClient
        .post<AuthResponse>('/auth/refresh', undefined, {
          skipAuthHandler: true,
        })
        .then((res) => res.data)
        .finally(() => {
          inFlightRefresh = null;
        });
    }
    return inFlightRefresh;
  },

  async logout(): Promise<void> {
    await httpClient.post('/auth/logout', undefined, {
      skipAuthHandler: true,
    });
  },

  async getCurrentUser(): Promise<CurrentUserResponse> {
    const { data } = await httpClient.get<CurrentUserResponse>('/auth/me');
    return data;
  },
};
