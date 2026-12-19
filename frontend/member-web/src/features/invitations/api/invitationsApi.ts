import { httpClient } from '../../../shared/api/httpClient';
import type { Invitation, InvitationActionRequest } from '../types';

/**
 * Group Service invitation API module:
 * - GET  /api/invitations?inviteeUserId={id}
 * - GET  /api/invitations/{invitationId}
 * - POST /api/invitations/{invitationId}/accept  { actingUserId }
 * - POST /api/invitations/{invitationId}/reject  { actingUserId }
 */
export const invitationsApi = {
  async listInvitationsForUser(inviteeUserId: string): Promise<Invitation[]> {
    const response = await httpClient.get<Invitation[]>('/invitations', {
      params: { inviteeUserId },
    });
    return response.data;
  },

  async getInvitationById(invitationId: string): Promise<Invitation> {
    const response = await httpClient.get<Invitation>(`/invitations/${invitationId}`);
    return response.data;
  },

  async acceptInvitation(
    invitationId: string,
    payload: InvitationActionRequest,
  ): Promise<Invitation> {
    const response = await httpClient.post<Invitation>(
      `/invitations/${invitationId}/accept`,
      payload,
    );
    return response.data;
  },

  async rejectInvitation(
    invitationId: string,
    payload: InvitationActionRequest,
  ): Promise<Invitation> {
    const response = await httpClient.post<Invitation>(
      `/invitations/${invitationId}/reject`,
      payload,
    );
    return response.data;
  },
};
