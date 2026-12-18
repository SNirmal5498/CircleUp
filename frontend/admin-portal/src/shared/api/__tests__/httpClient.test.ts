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
});
