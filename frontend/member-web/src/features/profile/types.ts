/**
 * Profile feature types.
 *
 * These mirror the User Service DTOs:
 * - GET /api/users/me and GET /api/users/{userId} respond with UserProfile;
 * - POST /api/users derives userId from the verified JWT subject (never client input);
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
