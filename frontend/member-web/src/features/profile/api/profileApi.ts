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

export interface UserSearchResult {
  userId: string;
  fullName: string;
  email: string;
  profileImage: string | null;
}

export async function searchUsers(
  query: string,
  limit = 10,
  signal?: AbortSignal,
): Promise<UserSearchResult[]> {
  const response = await httpClient.get<UserSearchResult[]>('/users/search', {
    params: { q: query, limit },
    timeout: PROFILE_REQUEST_TIMEOUT_MS,
    signal,
  });
  return response.data;
}

export async function fetchUsersBatch(
  userIds: readonly string[],
  signal?: AbortSignal,
): Promise<UserSearchResult[]> {
  const uniqueIds = Array.from(
    new Set(userIds.map((id) => id.trim()).filter(Boolean)),
  );
  if (uniqueIds.length === 0) {
    return [];
  }
  const response = await httpClient.post<UserSearchResult[]>(
    '/users/batch',
    { userIds: uniqueIds },
    {
      timeout: PROFILE_REQUEST_TIMEOUT_MS,
      signal,
    },
  );
  return Array.isArray(response.data) ? response.data : [];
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

export interface AvatarUploadResponse {
  avatarUrl: string;
  contentType: string;
  sizeBytes: number;
}

export async function uploadProfileAvatar(
  file: File,
  onProgress?: (percent: number) => void,
): Promise<AvatarUploadResponse> {
  const formData = new FormData();
  formData.append('file', file);
  const response = await httpClient.post<AvatarUploadResponse>(
    '/media/avatars',
    formData,
    {
      timeout: 30_000,
      onUploadProgress: (event) => {
        if (!onProgress) return;
        const total = event.total ?? file.size;
        if (total > 0) {
          onProgress(Math.min(100, Math.round((event.loaded / total) * 100)));
        }
      },
    },
  );
  return response.data;
}
