export interface ApiErrorDetail {
  field: string;
  message: string;
}

/**
 * Standardized CircleUp API error response aligned with ADR 0001 Section 7.2.
 */
export interface ApiErrorResponse {
  timestamp?: string;
  status: number;
  error?: string;
  code?: string;
  message: string;
  path?: string;
  details?: ApiErrorDetail[];
  correlationId?: string;
}

export interface PaginatedResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}
