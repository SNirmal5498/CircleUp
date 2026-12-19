import { describe, expect, it, vi } from 'vitest';
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios';
import { ApiClientError } from '../apiError';
import { createHttpClient } from '../httpClient';
import { createInMemoryTokenStorage } from '../../auth/tokenStorage';

describe('admin httpClient', () => {
  it('defaults baseURL to /api and attaches Bearer token from TokenStorage', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('admin-test-token');

    let capturedConfig: InternalAxiosRequestConfig | undefined;
    const adapter: AxiosAdapter = async (config) => {
      capturedConfig = config;
      return {
        data: { ok: true },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };

    const client = createHttpClient({ storage });
    client.defaults.adapter = adapter;

    await client.get('/admin/health');

    expect(client.defaults.baseURL).toBe('/api');
    expect(capturedConfig?.headers.get('Authorization')).toBe('Bearer admin-test-token');
    expect(capturedConfig?.params).toBeUndefined();
  });

  it('clears token and invokes onUnauthorized on 401 responses', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('expired-admin-token');
    const onUnauthorized = vi.fn();

    const adapter: AxiosAdapter = async (config) => {
      throw {
        isAxiosError: true,
        config,
        message: 'Unauthorized',
        response: {
          status: 401,
          statusText: 'Unauthorized',
          headers: {},
          config,
          data: {
            status: 401,
            code: 'UNAUTHORIZED',
            message: 'Admin session expired.',
          },
        },
      };
    };

    const client = createHttpClient({ storage, onUnauthorized });
    client.defaults.adapter = adapter;

    await expect(client.get('/admin/rules')).rejects.toMatchObject({
      name: 'ApiClientError',
      status: 401,
      code: 'UNAUTHORIZED',
      isUnauthorized: true,
    } satisfies Partial<ApiClientError>);

    expect(storage.getAccessToken()).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('skips clearing token and onUnauthorized when skipAuthHandler is true', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('existing-admin-token');
    const onUnauthorized = vi.fn();

    const adapter: AxiosAdapter = async (config) => {
      throw {
        isAxiosError: true,
        config,
        message: 'Unauthorized',
        response: {
          status: 401,
          statusText: 'Unauthorized',
          headers: {},
          config,
          data: {
            status: 401,
            code: 'INVALID_CREDENTIALS',
            message: 'Invalid email or password.',
          },
        },
      };
    };

    const client = createHttpClient({ storage, onUnauthorized });
    client.defaults.adapter = adapter;

    await expect(
      client.post('/auth/login', { email: 'a@b.com', password: 'wrong' }, { skipAuthHandler: true }),
    ).rejects.toMatchObject({
      status: 401,
      code: 'INVALID_CREDENTIALS',
    } satisfies Partial<ApiClientError>);

    expect(storage.getAccessToken()).toBe('existing-admin-token');
    expect(onUnauthorized).not.toHaveBeenCalled();
  });

  it('extracts Retry-After seconds on 429 responses', async () => {
    const adapter: AxiosAdapter = async (config) => {
      throw {
        isAxiosError: true,
        config,
        message: 'Too Many Requests',
        response: {
          status: 429,
          statusText: 'Too Many Requests',
          headers: { 'retry-after': '90' },
          config,
          data: {
            status: 429,
            code: 'RATE_LIMIT_EXCEEDED',
            message: 'Too many attempts.',
            correlationId: 'admin-429',
          },
        },
      };
    };

    const client = createHttpClient();
    client.defaults.adapter = adapter;

    await expect(client.post('/auth/login', {})).rejects.toMatchObject({
      status: 429,
      code: 'RATE_LIMIT_EXCEEDED',
      retryAfterSeconds: 90,
      correlationId: 'admin-429',
    } satisfies Partial<ApiClientError>);
  });
});
