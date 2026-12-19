import { httpClient } from '../../../shared/api/httpClient';
import type { Invitation, InvitationActionRequest } from '../types';

/**
 * Group Service invitation API module. Only implemented endpoints are called:
 * - GET  /api/invitations/{invitationId}
 * - POST /api/invitations/{invitationId}/accept  { actingUserId }
 * - POST /api/invitations/{invitationId}/reject  { actingUserId }
 * There is intentionally no listing call: Group Service does not expose an
 * invitations-by-user endpoint yet.
 */
export const invitationsApi = {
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
