/**
 * Groups feature types, mirroring Group Service DTOs exactly:
 * - GET /api/groups?memberUserId=... responds with GroupSummary fields;
 * - GET /api/groups/{groupId} responds with GroupDetails (members included);
 * - POST /api/groups accepts CreateGroupRequest fields.
 */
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
}

export interface GroupDetails {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
  members: GroupMember[];
}

export interface CreateGroupRequest {
  name: string;
  description?: string;
  createdByUserId: string;
}
