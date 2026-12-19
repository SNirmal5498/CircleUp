/**
 * Invitations feature types, mirroring Group Service InvitationResponseDTO:
 * status values are PENDING, ACCEPTED or DECLINED.
 */
export interface Invitation {
  invitationId: string;
  groupId: string;
  inviteeUserId: string;
  invitedByUserId: string;
  status: 'PENDING' | 'ACCEPTED' | 'DECLINED';
  createdAt: string | null;
}

export interface InvitationActionRequest {
  actingUserId: string;
}
