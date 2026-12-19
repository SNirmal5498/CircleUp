import { httpClient } from '../../../shared/api/httpClient';
import type { UserProfile, UserProfileUpdateRequest } from '../types';

/**
 * Thin API layer for the profile feature.
 *
 * Conventions honoured (see src/shared/api/httpClient.ts):
 * - The shared client already prefixes '/api', attaches the bearer token and
 *   normalizes failures into ApiClientError, so paths are written WITHOUT the
 *   '/api' prefix and callers simply catch ApiClientError.
 * - No endpoint beyond the implemented User Service contract is called.
 */
export async function fetchUserProfile(userId: string): Promise<UserProfile> {
  const response = await httpClient.get<UserProfile>(`/users/${userId}`);
  return response.data;
}

export async function updateUserProfile(
  userId: string,
  request: UserProfileUpdateRequest,
): Promise<UserProfile> {
  const response = await httpClient.put<UserProfile>(`/users/${userId}`, request);
  return response.data;
}
