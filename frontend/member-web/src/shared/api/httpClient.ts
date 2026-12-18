import axios, {
  type AxiosError,
  type AxiosInstance,
  type AxiosRequestConfig,
  type InternalAxiosRequestConfig,
} from 'axios';
import { normalizeApiError } from './apiError';
import { tokenStorage, type TokenStorage } from '../auth/tokenStorage';

export interface HttpClientOptions {
  baseURL?: string;
  timeoutMs?: number;
  storage?: TokenStorage;
  onUnauthorized?: () => void;
  /**
   * Optional hook for future token refresh integration once backend refresh contract is agreed.
   * Should return a fresh access token, or null if refresh failed/unavailable.
   */
  refreshAccessToken?: () => Promise<string | null>;
}

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

const DEFAULT_API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api';

export function createHttpClient(options: HttpClientOptions = {}): AxiosInstance {
  const storage = options.storage ?? tokenStorage;
  let refreshPromise: Promise<string | null> | null = null;

  const client = axios.create({
    baseURL: options.baseURL ?? DEFAULT_API_BASE_URL,
    timeout: options.timeoutMs ?? 15_000,
    headers: {
      'Content-Type': 'application/json',
    },
  });

  client.interceptors.request.use((config) => {
    const token = storage.getAccessToken();
    if (token) {
      config.headers.set('Authorization', `Bearer ${token}`);
    }
    return config;
  });

  client.interceptors.response.use(
    (response) => response,
    async (error: AxiosError) => {
      const originalRequest = error.config as RetryableRequestConfig | undefined;
      const status = error.response?.status;

      if (status === 401 && originalRequest && !originalRequest._retry) {
        if (options.refreshAccessToken) {
          originalRequest._retry = true;
          try {
            if (!refreshPromise) {
              refreshPromise = options.refreshAccessToken().finally(() => {
                refreshPromise = null;
              });
            }
            const nextToken = await refreshPromise;
            if (nextToken) {
              storage.setAccessToken(nextToken);
              originalRequest.headers.set('Authorization', `Bearer ${nextToken}`);
              return client.request(originalRequest as AxiosRequestConfig);
            }
          } catch {
            // Fall through to unauthorized cleanup below.
          }
        }

        storage.clearAccessToken();
        options.onUnauthorized?.();
      }

      return Promise.reject(normalizeApiError(error));
    },
  );

  return client;
}

export const httpClient = createHttpClient();
