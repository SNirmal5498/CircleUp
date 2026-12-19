import { httpClient } from '../../../shared/api/httpClient';
import type { CreateGroupRequest, GroupDetails, GroupSummary } from '../types';

/**
 * Group Service API module (feature-owned). Conventions:
 * - Uses the shared httpClient; paths omit the '/api' prefix that the shared
 *   client prepends, bearer tokens are attached by the shared client, and
 *   failures surface as ApiClientError.
 * - Only endpoints implemented by Group Service are called.
 */
export const groupsApi = {
  async listGroupsForMember(memberUserId: string): Promise<GroupSummary[]> {
    const response = await httpClient.get<GroupSummary[]>('/groups', {
      params: { memberUserId },
    });
    return response.data;
  },

  async getGroupById(groupId: string): Promise<GroupDetails> {
    const response = await httpClient.get<GroupDetails>(`/groups/${groupId}`);
    return response.data;
  },

  async createGroup(payload: CreateGroupRequest): Promise<GroupDetails> {
    const response = await httpClient.post<GroupDetails>('/groups', payload);
    return response.data;
  },
};
