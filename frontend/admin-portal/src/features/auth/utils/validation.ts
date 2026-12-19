import { ApiClientError } from '../../../shared/api/apiError';

export const MAX_EMAIL_LENGTH = 255;
export const MAX_PASSWORD_CHARS = 72;
export const MAX_PASSWORD_BYTES = 72;

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const utf8Encoder = new TextEncoder();

export interface AdminLoginFormErrors {
  email?: string;
  password?: string;
}

export function getUtf8ByteLength(value: string): number {
  return utf8Encoder.encode(value).length;
}

export function validateEmail(rawEmail: string): string | undefined {
  const email = rawEmail.trim();
  if (!email) {
    return 'Email is required.';
  }
  if (email.length > MAX_EMAIL_LENGTH) {
    return `Email must not exceed ${MAX_EMAIL_LENGTH} characters.`;
  }
  if (!EMAIL_PATTERN.test(email)) {
    return 'Enter a valid email address.';
  }
  return undefined;
}

export function validateLoginPassword(password: string): string | undefined {
  if (!password || password.trim().length === 0) {
    return 'Password is required.';
  }
  if (password.length > MAX_PASSWORD_CHARS) {
    return `Password must not exceed ${MAX_PASSWORD_CHARS} characters.`;
  }
  if (getUtf8ByteLength(password) > MAX_PASSWORD_BYTES) {
    return `Password must not exceed ${MAX_PASSWORD_BYTES} UTF-8 bytes.`;
  }
  return undefined;
}

export function validateAdminLoginForm(email: string, password: string): AdminLoginFormErrors {
  const errors: AdminLoginFormErrors = {};
  const emailError = validateEmail(email);
  const passwordError = validateLoginPassword(password);

  if (emailError) {
    errors.email = emailError;
  }
  if (passwordError) {
    errors.password = passwordError;
  }

  return errors;
}

export function formatRetryAfter(seconds: number): string {
  if (seconds < 60) {
    return `${seconds} second${seconds === 1 ? '' : 's'}`;
  }
  const minutes = Math.ceil(seconds / 60);
  return `${minutes} minute${minutes === 1 ? '' : 's'}`;
}

export interface PresentedAdminAuthError {
  title: string;
  message: string;
  fieldErrors: Record<string, string>;
  correlationId?: string;
}

export function presentAdminAuthError(error: unknown): PresentedAdminAuthError {
  if (!(error instanceof ApiClientError)) {
    return {
      title: 'Something went wrong',
      message: 'An unexpected error occurred. Please try again.',
      fieldErrors: {},
    };
  }

  const fieldErrors: Record<string, string> = {};
  for (const detail of error.details) {
    if (detail.field && detail.message) {
      fieldErrors[detail.field] = detail.message;
    }
  }

  if (error.isNetworkError) {
    return {
      title: 'Connection unavailable',
      message:
        'Unable to reach the authentication service. Please check your connection and try again.',
      fieldErrors,
      correlationId: error.correlationId,
    };
  }

  switch (error.status) {
    case 400:
      return {
        title: 'Please review your details',
        message: error.message || 'Some fields are invalid.',
        fieldErrors,
        correlationId: error.correlationId,
      };
    case 401:
      return {
        title: 'Sign in failed',
        message: 'Invalid email or password.',
        fieldErrors,
        correlationId: error.correlationId,
      };
    case 403:
      return {
        title: 'Access denied',
        message: error.message || 'This account does not have permission to sign in.',
        fieldErrors,
        correlationId: error.correlationId,
      };
    case 429: {
      const waitText =
        error.retryAfterSeconds !== undefined
          ? ` Please try again in ${formatRetryAfter(error.retryAfterSeconds)}.`
          : ' Please wait a moment and try again.';
      return {
        title: 'Too many attempts',
        message: `${error.message || 'Rate limit exceeded.'}${waitText}`,
        fieldErrors,
        correlationId: error.correlationId,
      };
    }
    case 503:
      return {
        title: 'Service temporarily unavailable',
        message:
          error.message ||
          'Authentication protection is temporarily unavailable. Please try again shortly.',
        fieldErrors,
        correlationId: error.correlationId,
      };
    default:
      return {
        title: 'Request failed',
        message: 'We could not complete your request right now. Please try again.',
        fieldErrors,
        correlationId: error.correlationId,
      };
  }
}

export function resolveSafeAdminRedirectPath(state: unknown, fallback = '/console'): string {
  if (!state || typeof state !== 'object') {
    return fallback;
  }

  const from = (state as { from?: unknown }).from;
  if (typeof from !== 'string') {
    return fallback;
  }

  if (!from.startsWith('/') || from.startsWith('//') || from === '/login' || from === '/unauthorized') {
    return fallback;
  }

  return from;
}
