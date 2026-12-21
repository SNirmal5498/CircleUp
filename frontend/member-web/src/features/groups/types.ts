/**
 * Groups feature types, mirroring Group Service DTOs:
 * - GET    /api/groups?includeArchived=false -> GroupSummary[]
 * - GET    /api/groups/{groupId}             -> GroupDetails
 * - POST   /api/groups                       -> GroupDetails
 * - PUT    /api/groups/{groupId}             -> GroupDetails
 * - POST   /api/groups/{groupId}/archive     -> GroupDetails
 * - GET    /api/groups/{groupId}/members     -> GroupMember[]
 * - PATCH  /api/groups/{groupId}/members/{userId}/role -> GroupMember
 * - DELETE /api/groups/{groupId}/members/{userId}      -> 204
 * - POST   /api/groups/{groupId}/leave                 -> 204
 */
export type GroupStatus = 'ACTIVE' | 'ARCHIVED';
export type GroupRole = 'OWNER' | 'MEMBER';

export interface GroupMember {
  userId: string;
  role: string;
  memberSince: string | null;
}

export interface GroupSummary {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
  status?: GroupStatus;
  archivedAt?: string | null;
  updatedAt?: string | null;
}

export interface GroupDetails {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
  members: GroupMember[];
  status?: GroupStatus;
  archivedAt?: string | null;
  updatedAt?: string | null;
}

export interface CreateGroupRequest {
  name: string;
  description?: string;
  createdByUserId?: string;
}

export interface UpdateGroupRequest {
  name?: string;
  description?: string;
}

export interface UpdateMemberRoleRequest {
  role: GroupRole;
}
