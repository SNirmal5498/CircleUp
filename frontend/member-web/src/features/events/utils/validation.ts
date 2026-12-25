import type { ApiClientError } from '../../../shared/api/apiError';
import type { CreateEventRequest, UpdateEventRequest } from '../types/event';
import { parseLocalDateTimeInputToIso } from './datetime';

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export interface EventFormValues {
  groupId: string;
  title: string;
  description: string;
  location: string;
  startTime: string;
  endTime: string;
  rsvpDeadline: string;
  maxAttendees: string;
}

export interface EventFormErrors {
  groupId?: string;
  title?: string;
  description?: string;
  location?: string;
  startTime?: string;
  endTime?: string;
  rsvpDeadline?: string;
  maxAttendees?: string;
}

export type EventFormValidationResult =
  | {
      isValid: false;
      errors: EventFormErrors;
    }
  | {
      isValid: true;
      errors: EventFormErrors;
      createPayload: CreateEventRequest;
      updatePayload: UpdateEventRequest;
    };

export function isValidUuid(value: string): boolean {
  return UUID_PATTERN.test(value.trim());
}

export function validateEventForm(
  values: EventFormValues,
  options: {
    mode: 'create' | 'edit';
    now?: Date;
  },
): EventFormValidationResult {
  const errors: EventFormErrors = {};
  const referenceNow = options.now ?? new Date();

  const trimmedGroupId = values.groupId.trim();
  if (options.mode === 'create') {
    if (!trimmedGroupId) {
      errors.groupId = 'Group ID is required.';
    } else if (!isValidUuid(trimmedGroupId)) {
      errors.groupId = 'Group ID must be a valid UUID.';
    }
  }

  const trimmedTitle = values.title.trim();
  if (!trimmedTitle) {
    errors.title = 'Event title is required.';
  } else if (trimmedTitle.length > 255) {
    errors.title = 'Event title must not exceed 255 characters.';
  }

  const trimmedLocation = values.location.trim();
  if (trimmedLocation.length > 500) {
    errors.location = 'Location must not exceed 500 characters.';
  }

  const startIso = parseLocalDateTimeInputToIso(values.startTime);
  if (!values.startTime.trim()) {
    errors.startTime = 'Start date and time are required.';
  } else if (!startIso) {
    errors.startTime = 'Enter a valid start date and time.';
  } else if (new Date(startIso).getTime() <= referenceNow.getTime()) {
    errors.startTime = 'Event start time must be in the future.';
  }

  let endIso: string | null = null;
  if (values.endTime.trim()) {
    endIso = parseLocalDateTimeInputToIso(values.endTime);
    if (!endIso) {
      errors.endTime = 'Enter a valid end date and time.';
    } else if (
      startIso &&
      new Date(endIso).getTime() <= new Date(startIso).getTime()
    ) {
      errors.endTime = 'Event end time must be after its start time.';
    }
  }

  let deadlineIso: string | null = null;
  if (values.rsvpDeadline.trim()) {
    deadlineIso = parseLocalDateTimeInputToIso(values.rsvpDeadline);
    if (!deadlineIso) {
      errors.rsvpDeadline = 'Enter a valid RSVP deadline.';
    } else if (
      startIso &&
      new Date(deadlineIso).getTime() >= new Date(startIso).getTime()
    ) {
      errors.rsvpDeadline = 'RSVP deadline must be before the event start time.';
    }
  }

  let parsedMaxAttendees: number | null = null;
  const trimmedMax = values.maxAttendees.trim();
  if (trimmedMax) {
    if (!/^\d+$/.test(trimmedMax)) {
      errors.maxAttendees = 'Maximum attendees must be a whole positive number.';
    } else {
      const numeric = Number.parseInt(trimmedMax, 10);
      if (!Number.isSafeInteger(numeric) || numeric < 1) {
        errors.maxAttendees = 'Maximum attendees must be at least 1.';
      } else {
        parsedMaxAttendees = numeric;
      }
    }
  }

  const isValid =
    !errors.groupId &&
    !errors.title &&
    !errors.description &&
    !errors.location &&
    !errors.startTime &&
    !errors.endTime &&
    !errors.rsvpDeadline &&
    !errors.maxAttendees;

  if (!isValid || !startIso) {
    return { isValid: false, errors };
  }

  const trimmedDescription = values.description.trim();

  const updatePayload: UpdateEventRequest = {
    title: trimmedTitle,
    description: trimmedDescription || null,
    location: trimmedLocation || null,
    startTime: startIso,
    endTime: endIso,
    rsvpDeadline: deadlineIso,
    maxAttendees: parsedMaxAttendees,
  };

  const createPayload: CreateEventRequest = {
    groupId: trimmedGroupId,
    ...updatePayload,
  };

  return {
    isValid: true,
    errors,
    createPayload,
    updatePayload,
  };
}

export function formatApiErrorSummary(error: ApiClientError): string {
  if (error.details.length === 0) {
    return error.message;
  }
  const detailText = error.details
    .map((detail) => `${detail.field}: ${detail.message}`)
    .join('; ');
  return `${error.message} (${detailText})`;
}
