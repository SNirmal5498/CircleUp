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
 * - The shared client already prefixes '/api', attaches the bearer token and
 *   normalizes failures into ApiClientError, so paths are written WITHOUT the
 *   '/api' prefix and callers simply catch ApiClientError.
 * - No endpoint beyond the implemented User Service contract is called.
 */
export const PROFILE_REQUEST_TIMEOUT_MS = 10_000;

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
