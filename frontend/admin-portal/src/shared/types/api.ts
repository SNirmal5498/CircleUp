export interface ApiErrorDetail {
  field: string;
  message: string;
}

/**
 * Proposed CircleUp error response envelope (pending final backend contract sign-off).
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
