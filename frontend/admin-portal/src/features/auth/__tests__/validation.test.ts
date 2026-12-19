import { describe, expect, it } from 'vitest';
import { ApiClientError } from '../../../shared/api/apiError';
import {
  getUtf8ByteLength,
  presentAdminAuthError,
  resolveSafeAdminRedirectPath,
  validateAdminLoginForm,
} from '../utils/validation';

describe('admin auth validation utilities', () => {
  it('validates required, email format, and 72 UTF-8 byte password limits', () => {
    expect(validateAdminLoginForm('', '')).toEqual({
      email: 'Email is required.',
      password: 'Password is required.',
    });
    expect(validateAdminLoginForm('bad-email', 'secret')).toEqual({
      email: 'Enter a valid email address.',
    });

    const multibytePassword = 'é'.repeat(37); // 74 UTF-8 bytes
    expect(getUtf8ByteLength(multibytePassword)).toBe(74);
    expect(validateAdminLoginForm('admin@circleup.test', multibytePassword).password).toBe(
      'Password must not exceed 72 UTF-8 bytes.',
    );
  });

  it('formats 400, 401, 403, 429 with Retry-After, 503, and network errors safely', () => {
    expect(
      presentAdminAuthError(
        new ApiClientError({ status: 400, code: 'VALIDATION_ERROR', message: 'Invalid input.' }),
      ).title,
    ).toBe('Please review your details');

    expect(
      presentAdminAuthError(
        new ApiClientError({ status: 401, code: 'INVALID_CREDENTIALS', message: 'Bad login' }),
      ).message,
    ).toBe('Invalid email or password.');

    expect(
      presentAdminAuthError(
        new ApiClientError({ status: 403, code: 'ACCOUNT_DISABLED', message: 'Disabled.' }),
      ).title,
    ).toBe('Access denied');

    const rateLimited = presentAdminAuthError(
      new ApiClientError({
        status: 429,
        code: 'RATE_LIMIT_EXCEEDED',
        message: 'Too many login attempts.',
        retryAfterSeconds: 120,
        correlationId: 'admin-corr-429',
      }),
    );
    expect(rateLimited.message).toContain('2 minutes');
    expect(rateLimited.correlationId).toBe('admin-corr-429');

    expect(
      presentAdminAuthError(
        new ApiClientError({ status: 503, code: 'RATE_LIMITER_UNAVAILABLE', message: 'Down.' }),
      ).title,
    ).toBe('Service temporarily unavailable');

    expect(
      presentAdminAuthError(
        new ApiClientError({
          status: 0,
          code: 'NETWORK_ERROR',
          message: 'Offline',
          isNetworkError: true,
        }),
      ).title,
    ).toBe('Connection unavailable');
  });

  it('allows only safe internal admin redirect paths', () => {
    expect(resolveSafeAdminRedirectPath({ from: '/console' })).toBe('/console');
    expect(resolveSafeAdminRedirectPath({ from: 'https://evil.example' })).toBe('/console');
    expect(resolveSafeAdminRedirectPath({ from: '//evil.example' })).toBe('/console');
    expect(resolveSafeAdminRedirectPath({ from: '/login' })).toBe('/console');
    expect(resolveSafeAdminRedirectPath({ from: '/unauthorized' })).toBe('/console');
    expect(resolveSafeAdminRedirectPath(null)).toBe('/console');
  });
});
