import axios from 'axios';
import type { ApiErrorDetail, ApiErrorResponse } from '../types/api';

export class ApiClientError extends Error {
  readonly status: number;
  readonly code: string;
  readonly details: ApiErrorDetail[];
  readonly correlationId?: string;
  readonly retryAfterSeconds?: number;
  readonly isNetworkError: boolean;
  readonly isUnauthorized: boolean;

  constructor(params: {
    message: string;
    status: number;
    code?: string;
    details?: ApiErrorDetail[];
    correlationId?: string;
    retryAfterSeconds?: number;
    isNetworkError?: boolean;
  }) {
    super(params.message);
    this.name = 'ApiClientError';
    this.status = params.status;
    this.code = params.code ?? 'API_ERROR';
    this.details = params.details ?? [];
    this.correlationId = params.correlationId;
    this.retryAfterSeconds = params.retryAfterSeconds;
    this.isNetworkError = params.isNetworkError ?? false;
    this.isUnauthorized = params.status === 401;
  }
}

function isApiErrorResponse(value: unknown): value is Partial<ApiErrorResponse> {
  return typeof value === 'object' && value !== null;
}

function parseRetryAfterSeconds(headers: unknown): number | undefined {
  if (!headers || typeof headers !== 'object') {
    return undefined;
  }

  const headerMap = headers as { get?: (name: string) => unknown } & Record<string, unknown>;
  const rawValue =
    typeof headerMap.get === 'function'
      ? headerMap.get('retry-after')
      : (headerMap['retry-after'] ?? headerMap['Retry-After']);

  if (typeof rawValue !== 'string' && typeof rawValue !== 'number') {
    return undefined;
  }

  const trimmed = String(rawValue).trim();
  if (!/^\d+$/.test(trimmed)) {
    return undefined;
  }

  const parsed = Number.parseInt(trimmed, 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
}

export function normalizeApiError(error: unknown): ApiClientError {
  if (error instanceof ApiClientError) {
    return error;
  }

  if (axios.isAxiosError(error)) {
    const status = error.response?.status ?? 0;
    const data = error.response?.data;
    const retryAfterSeconds =
      status === 429 ? parseRetryAfterSeconds(error.response?.headers) : undefined;

    if (!error.response) {
      return new ApiClientError({
        message: 'Unable to reach the server. Please check your connection.',
        status: 0,
        code: 'NETWORK_ERROR',
        isNetworkError: true,
      });
    }

    if (isApiErrorResponse(data)) {
      return new ApiClientError({
        message:
          typeof data.message === 'string' && data.message.trim().length > 0
            ? data.message
            : error.message || 'Request failed.',
        status,
        code: typeof data.code === 'string' ? data.code : `HTTP_${status}`,
        details: Array.isArray(data.details) ? data.details : [],
        correlationId:
          typeof data.correlationId === 'string' ? data.correlationId : undefined,
        retryAfterSeconds,
      });
    }

    return new ApiClientError({
      message: error.message || `Request failed with status ${status}.`,
      status,
      code: `HTTP_${status}`,
      retryAfterSeconds,
    });
  }

  if (error instanceof Error) {
    return new ApiClientError({
      message: error.message,
      status: 0,
      code: 'UNEXPECTED_ERROR',
    });
  }

  return new ApiClientError({
    message: 'An unexpected error occurred.',
    status: 0,
    code: 'UNKNOWN_ERROR',
  });
}
