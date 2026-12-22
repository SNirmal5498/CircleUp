import { httpClient } from '../../../shared/api/httpClient';
import type {
  UserProfile,
  UserProfileCreateRequest,
  UserProfileUpdateRequest,
} from '../types';

/**
 * Thin API layer for the profile feature.
 *
 * Conventions honoured (see src/shared/api/httpClient.ts):
 * - The shared client already prefixes '/api', attaches the bearer token,
 *   handles single-flight refresh on 401, and normalizes failures into
 *   ApiClientError, so paths are written WITHOUT the '/api' prefix.
 * - Only implemented User Service endpoints are called.
 */
export const PROFILE_REQUEST_TIMEOUT_MS = 10_000;

export async function fetchCurrentUserProfile(
  signal?: AbortSignal,
): Promise<UserProfile> {
  const response = await httpClient.get<UserProfile>('/users/me', {
    timeout: PROFILE_REQUEST_TIMEOUT_MS,
    signal,
  });
  return response.data;
}

export async function fetchUserProfile(
  userId: string,
  signal?: AbortSignal,
): Promise<UserProfile> {
  const response = await httpClient.get<UserProfile>(`/users/${userId}`, {
    timeout: PROFILE_REQUEST_TIMEOUT_MS,
    signal,
  });
  return response.data;
}

export async function createUserProfile(
  request: UserProfileCreateRequest,
  signal?: AbortSignal,
): Promise<UserProfile> {
  const response = await httpClient.post<UserProfile>('/users', request, {
    timeout: PROFILE_REQUEST_TIMEOUT_MS,
    signal,
  });
  return response.data;
}

export async function updateUserProfile(
  userId: string,
  request: UserProfileUpdateRequest,
): Promise<UserProfile> {
  const response = await httpClient.put<UserProfile>(`/users/${userId}`, request, {
    timeout: PROFILE_REQUEST_TIMEOUT_MS,
  });
  return response.data;
}
