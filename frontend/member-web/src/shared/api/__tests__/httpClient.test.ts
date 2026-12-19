import { describe, expect, it, vi } from 'vitest';
import type { AxiosAdapter, InternalAxiosRequestConfig } from 'axios';
import { ApiClientError } from '../apiError';
import { createHttpClient } from '../httpClient';
import { createInMemoryTokenStorage } from '../../auth/tokenStorage';

describe('httpClient', () => {
  it('defaults baseURL to /api and attaches Bearer token from TokenStorage without modifying URL', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('test-token-value');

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

    await client.get('/health');

    expect(client.defaults.baseURL).toBe('/api');
    expect(capturedConfig?.headers.get('Authorization')).toBe('Bearer test-token-value');
    expect(capturedConfig?.url).toBe('/health');
    expect(capturedConfig?.params).toBeUndefined();
  });

  it('normalizes 401 responses, clears token, and invokes onUnauthorized', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('expired-token');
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
            code: 'TOKEN_EXPIRED',
            message: 'Access token has expired.',
          },
        },
      };
    };

    const client = createHttpClient({ storage, onUnauthorized });
    client.defaults.adapter = adapter;

    await expect(client.get('/protected')).rejects.toMatchObject({
      name: 'ApiClientError',
      status: 401,
      code: 'TOKEN_EXPIRED',
      message: 'Access token has expired.',
      isUnauthorized: true,
    } satisfies Partial<ApiClientError>);

    expect(storage.getAccessToken()).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it('skips clearing token and onUnauthorized when skipAuthHandler is true', async () => {
    const storage = createInMemoryTokenStorage();
    storage.setAccessToken('existing-token');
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

    expect(storage.getAccessToken()).toBe('existing-token');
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
          headers: { 'retry-after': '120' },
          config,
          data: {
            status: 429,
            code: 'RATE_LIMIT_EXCEEDED',
            message: 'Too many requests.',
            correlationId: 'corr-429',
          },
        },
      };
    };

    const client = createHttpClient();
    client.defaults.adapter = adapter;

    await expect(client.post('/auth/login', {})).rejects.toMatchObject({
      status: 429,
      code: 'RATE_LIMIT_EXCEEDED',
      retryAfterSeconds: 120,
      correlationId: 'corr-429',
    } satisfies Partial<ApiClientError>);
  });
});
