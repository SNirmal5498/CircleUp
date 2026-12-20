/**
 * Profile feature types.
 *
 * These mirror the User Service DTOs exactly:
 * - GET /api/users/{userId} responds with UserProfile fields;
 * - PUT /api/users/{userId} accepts partial UserProfileUpdateRequest fields
 *   where undefined means "leave unchanged"; email is not updatable.
 */
export interface UserProfile {
  userId: string;
  fullName: string;
  email: string;
  bio: string | null;
  profileImage: string | null;
}

export interface UserProfileCreateRequest {
  userId: string;
  fullName: string;
  email: string;
  bio?: string;
  profileImage?: string;
}

export interface UserProfileUpdateRequest {
  fullName?: string;
  bio?: string;
  profileImage?: string;
}
