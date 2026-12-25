export type EventStatus = 'SCHEDULED' | 'CANCELLED';

export type RsvpStatus = 'GOING' | 'MAYBE' | 'NOT_GOING';

export const RSVP_STATUSES: readonly RsvpStatus[] = [
  'GOING',
  'MAYBE',
  'NOT_GOING',
] as const;

export interface CreateEventRequest {
  groupId: string;
  title: string;
  description?: string | null;
  location?: string | null;
  startTime: string;
  endTime?: string | null;
  rsvpDeadline?: string | null;
  maxAttendees?: number | null;
}

export interface UpdateEventRequest {
  title: string;
  description?: string | null;
  location?: string | null;
  startTime: string;
  endTime?: string | null;
  rsvpDeadline?: string | null;
  maxAttendees?: number | null;
}

export interface EventSummaryResponse {
  id: string;
  groupId: string;
  title: string;
  location: string | null;
  startTime: string;
  endTime: string | null;
  maxAttendees: number | null;
  status: EventStatus;
}

export interface EventResponse {
  id: string;
  groupId: string;
  title: string;
  description: string | null;
  location: string | null;
  startTime: string;
  endTime: string | null;
  rsvpDeadline: string | null;
  maxAttendees: number | null;
  createdByUserId: string;
  status: EventStatus;
  createdAt: string;
  updatedAt: string;
}

export interface RsvpRequest {
  status: RsvpStatus;
}

export interface EventRsvpResponse {
  id: string;
  eventId: string;
  userId: string;
  status: RsvpStatus;
  createdAt: string;
  updatedAt: string;
}

export interface EventMemberOption {
  id: string;
  label?: string;
  email?: string;
  role?: string;
}

/**
 * Mirrors Group Service GroupSummaryDTO for read-only group selection.
 */
export interface GroupSummaryOption {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
}

/**
 * Mirrors Group Service GroupMemberDTO inside GroupResponseDTO.
 */
export interface GroupMemberRecord {
  userId: string;
  role: string;
  memberSince: string | null;
}

/**
 * Mirrors Group Service GroupResponseDTO for reading group members and ownership.
 */
export interface GroupDetailsRecord {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
  members: GroupMemberRecord[];
}
