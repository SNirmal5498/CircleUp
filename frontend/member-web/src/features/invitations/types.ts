/**
 * Invitations feature types, mirroring Group Service InvitationResponseDTO:
 * status values are PENDING, ACCEPTED, DECLINED, or CANCELLED.
 */
export type InvitationStatus = 'PENDING' | 'ACCEPTED' | 'DECLINED' | 'CANCELLED';

export interface Invitation {
  invitationId: string;
  groupId: string;
  inviteeUserId: string;
  invitedByUserId: string;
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
