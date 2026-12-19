import { describe, expect, it } from 'vitest';
import { ApiClientError } from '../../../shared/api/apiError';
import {
  getUtf8ByteLength,
  presentAuthError,
  resolveSafeRedirectPath,
  validateLoginForm,
  validateRegisterForm,
} from '../utils/validation';

describe('auth validation utilities', () => {
  it('validates login email and password rules', () => {
    expect(validateLoginForm('', '')).toEqual({
      email: 'Email is required.',
      password: 'Password is required.',
    });
    expect(validateLoginForm('not-an-email', 'secret')).toEqual({
      email: 'Enter a valid email address.',
    });
    expect(validateLoginForm('member@circleup.test', 'valid-pass')).toEqual({});
  });

  it('validates registration password min length, max 72 UTF-8 bytes, and confirmation', () => {
    expect(validateRegisterForm('member@circleup.test', 'short', 'short').password).toBe(
      'Password must be at least 8 characters.',
    );

    const multibytePassword = 'é'.repeat(37); // 37 chars, 74 UTF-8 bytes
    expect(multibytePassword.length).toBeLessThan(72);
    expect(getUtf8ByteLength(multibytePassword)).toBe(74);
    expect(validateRegisterForm('member@circleup.test', multibytePassword, multibytePassword).password).toBe(
      'Password must not exceed 72 UTF-8 bytes.',
    );

    expect(
      validateRegisterForm('member@circleup.test', 'Password123', 'Password999').confirmPassword,
    ).toBe('Passwords do not match.');
  });

  it('formats 401, 403, 409, 429 with Retry-After, and 503 errors safely', () => {
    expect(
      presentAuthError(
        new ApiClientError({ status: 401, code: 'INVALID_CREDENTIALS', message: 'Bad login' }),
        'login',
      ).message,
    ).toBe('Invalid email or password.');

    expect(
      presentAuthError(
        new ApiClientError({ status: 403, code: 'ACCOUNT_DISABLED', message: 'Disabled.' }),
        'login',
      ).title,
    ).toBe('Account disabled');

    expect(
      presentAuthError(
        new ApiClientError({ status: 409, code: 'DUPLICATE_EMAIL', message: 'Exists.' }),
        'register',
      ).fieldErrors.email,
    ).toBe('An account with this email already exists.');

    const rateLimited = presentAuthError(
      new ApiClientError({
        status: 429,
        code: 'RATE_LIMIT_EXCEEDED',
        message: 'Too many login attempts.',
        retryAfterSeconds: 120,
        correlationId: 'req-429',
      }),
      'login',
    );
    expect(rateLimited.message).toContain('2 minutes');
    expect(rateLimited.correlationId).toBe('req-429');

    expect(
      presentAuthError(
        new ApiClientError({ status: 503, code: 'RATE_LIMITER_UNAVAILABLE', message: 'Down.' }),
        'login',
      ).title,
    ).toBe('Service temporarily unavailable');
  });

  it('only allows safe internal redirect paths', () => {
    expect(resolveSafeRedirectPath({ from: '/workspace' })).toBe('/workspace');
    expect(resolveSafeRedirectPath({ from: 'https://evil.example' })).toBe('/workspace');
    expect(resolveSafeRedirectPath({ from: '//evil.example' })).toBe('/workspace');
    expect(resolveSafeRedirectPath({ from: '/login' })).toBe('/workspace');
    expect(resolveSafeRedirectPath(null)).toBe('/workspace');
  });
});
