import { httpClient } from '../../../shared/api/httpClient';
import type {
  AuthResponse,
  CurrentUserResponse,
  LoginRequest,
  RegisterRequest,
} from '../../../shared/types/auth';

let inFlightRefresh: Promise<AuthResponse> | null = null;

export interface MessageResponse {
  message: string;
}

/**
 * Auth Service API client targeting the CircleUp backend contracts:
 * - POST /api/auth/register
 * - POST /api/auth/login
 * - POST /api/auth/refresh (single-flight to avoid rotating the same cookie concurrently)
 * - POST /api/auth/logout
 * - POST /api/auth/verify-email
 * - POST /api/auth/resend-verification
 * - GET  /api/auth/me
 */
export const authApi = {
  async register(payload: RegisterRequest): Promise<AuthResponse> {
    const { data } = await httpClient.post<AuthResponse>('/auth/register', payload, {
      skipAuthHandler: true,
    });
    return data;
  },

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

  async verifyEmail(token: string): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>(
      '/auth/verify-email',
      { token },
      { skipAuthHandler: true, timeout: 15000 },
    );
    return data;
  },

  async resendVerification(email: string): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>(
      '/auth/resend-verification',
      { email },
      { skipAuthHandler: true },
    );
    return data;
  },

  async forgotPassword(email: string): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>(
      '/auth/forgot-password',
      { email },
      { skipAuthHandler: true, timeout: 15000 },
    );
    return data;
  },

  async resetPassword(token: string, newPassword: string): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>(
      '/auth/reset-password',
      { token, newPassword },
      { skipAuthHandler: true, timeout: 15000 },
    );
    return data;
  },

  async changePassword(
    currentPassword: string,
    newPassword: string,
  ): Promise<MessageResponse> {
    const { data } = await httpClient.post<MessageResponse>(
      '/auth/change-password',
      { currentPassword, newPassword },
    );
    return data;
  },
};
