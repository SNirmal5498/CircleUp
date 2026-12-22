/**
 * Invitations feature types, mirroring Group Service InvitationResponseDTO:
 * status values are PENDING, ACCEPTED, DECLINED, or CANCELLED.
 */
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'CANCELLED';

export interface Invitation {
  invitationId: string;
  groupId: string;
  groupName?: string | null;
  inviteeUserId: string;
  invitedByUserId: string;
  inviterName?: string | null;
  status: InvitationStatus;
  createdAt: string | null;
  updatedAt?: string | null;
}

export interface CreateInvitationRequest {
  inviteeUserId: string;
}

export interface InvitationActionRequest {
  actingUserId: string;
}
