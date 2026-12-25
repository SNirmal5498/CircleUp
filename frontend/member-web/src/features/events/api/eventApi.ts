import { normalizeApiError } from '../../../shared/api/apiError';
import { httpClient } from '../../../shared/api/httpClient';
import type {
  CreateEventRequest,
  EventMemberOption,
  EventResponse,
  EventRsvpResponse,
  EventSummaryResponse,
  GroupDetailsRecord,
  GroupMemberRecord,
  GroupSummaryOption,
  RsvpRequest,
  UpdateEventRequest,
} from '../types/event';

const EVENTS_BASE_PATH = '/events';
const GROUPS_BASE_PATH = '/groups';

export function mapGroupMembersToEventOptions(
  members: readonly GroupMemberRecord[],
): EventMemberOption[] {
  return members.map((member) => ({
    id: member.userId,
    label: member.role ? `${member.userId} (${member.role})` : member.userId,
    role: member.role,
  }));
}

export function formatEventMemberName(
  userId: string,
  members?: readonly EventMemberOption[],
): string {
  const match = members?.find(
    (member) => member.id.toLowerCase() === userId.toLowerCase(),
  );
  if (match?.label) {
    return match.label;
  }
  if (match?.email) {
    return match.email;
  }
  const trimmed = userId.trim();
  if (/^[0-9a-f]{8}-[0-9a-f]{4}-/i.test(trimmed)) {
    return `Member ${trimmed.slice(0, 8)}`;
  }
  return trimmed;
}

export const eventApi = {
  async listByGroup(groupId: string): Promise<EventSummaryResponse[]> {
    const response = await httpClient.get<EventSummaryResponse[]>(
      `${EVENTS_BASE_PATH}/group/${encodeURIComponent(groupId)}`,
    );
    return response.data;
  },

  async getById(eventId: string): Promise<EventResponse> {
    const response = await httpClient.get<EventResponse>(
      `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}`,
    );
    return response.data;
  },

  async create(payload: CreateEventRequest): Promise<EventResponse> {
    const response = await httpClient.post<EventResponse>(
      EVENTS_BASE_PATH,
      payload,
    );
    return response.data;
  },

  async update(
    eventId: string,
    payload: UpdateEventRequest,
  ): Promise<EventResponse> {
    const response = await httpClient.put<EventResponse>(
      `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}`,
      payload,
    );
    return response.data;
  },

  async cancel(eventId: string): Promise<EventResponse> {
    const response = await httpClient.delete<EventResponse>(
      `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}`,
    );
    return response.data;
  },

  async submitRsvp(
    eventId: string,
    payload: RsvpRequest,
  ): Promise<EventRsvpResponse> {
    const response = await httpClient.post<EventRsvpResponse>(
      `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}/rsvps`,
      payload,
    );
    return response.data;
  },

  async listRsvps(eventId: string): Promise<EventRsvpResponse[]> {
    const response = await httpClient.get<EventRsvpResponse[]>(
      `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}/rsvps`,
    );
    return response.data;
  },

  /**
   * Returns null when the authenticated user has not submitted an RSVP yet (404).
   */
  async getMyRsvp(eventId: string): Promise<EventRsvpResponse | null> {
    try {
      const response = await httpClient.get<EventRsvpResponse>(
        `${EVENTS_BASE_PATH}/${encodeURIComponent(eventId)}/rsvps/me`,
      );
      return response.data;
    } catch (error) {
      const apiError = normalizeApiError(error);
      if (apiError.status === 404) {
        return null;
      }
      throw apiError;
    }
  },

  /**
   * Read-only consumption of Group Service's published contract to list the signed-in user's groups.
   */
  async listGroupsForMember(memberUserId: string): Promise<GroupSummaryOption[]> {
    const response = await httpClient.get<GroupSummaryOption[]>(
      GROUPS_BASE_PATH,
      { params: { memberUserId } },
    );
    return response.data;
  },

  /**
   * Read-only consumption of Group Service's published contract to fetch group details & members.
   */
  async getGroupDetails(groupId: string): Promise<GroupDetailsRecord> {
    const response = await httpClient.get<GroupDetailsRecord>(
      `${GROUPS_BASE_PATH}/${encodeURIComponent(groupId)}`,
    );
    return response.data;
  },
};
