import { describe, expect, it } from 'vitest';
import {
  formatIsoToLocalDateTimeInput,
  parseLocalDateTimeInputToIso,
} from '../utils/datetime';
import { validateEventForm, type EventFormValues } from '../utils/validation';

const VALID_GROUP_ID = '11111111-1111-4111-8111-111111111111';
const NOW = new Date('2026-12-25T10:00:00.000Z');

function createLocalFutureInput(hoursFromNow: number): string {
  const target = new Date(NOW.getTime() + hoursFromNow * 60 * 60 * 1000);
  return formatIsoToLocalDateTimeInput(target.toISOString());
}

describe('event datetime helpers', () => {
  it('converts local datetime input to ISO string and back', () => {
    const iso = parseLocalDateTimeInputToIso('2026-12-28T18:30');
    expect(iso).not.toBeNull();
    expect(formatIsoToLocalDateTimeInput(iso)).toBe('2026-12-28T18:30');
  });

  it('rejects invalid calendar dates and malformed inputs', () => {
    expect(parseLocalDateTimeInputToIso('')).toBeNull();
    expect(parseLocalDateTimeInputToIso('2026-02-30T12:00')).toBeNull();
    expect(parseLocalDateTimeInputToIso('not-a-date')).toBeNull();
  });
});

describe('validateEventForm', () => {
  const baseValues: EventFormValues = {
    groupId: VALID_GROUP_ID,
    title: 'Year-End Meetup',
    description: '  Games and dinner  ',
    location: '  Clubhouse  ',
    startTime: createLocalFutureInput(24),
    endTime: createLocalFutureInput(27),
    rsvpDeadline: createLocalFutureInput(12),
    maxAttendees: '25',
  };

  it('returns valid create and update payloads for valid inputs', () => {
    const result = validateEventForm(baseValues, { mode: 'create', now: NOW });
    expect(result.isValid).toBe(true);
    if (!result.isValid) {
      return;
    }

    expect(result.createPayload).toEqual({
      groupId: VALID_GROUP_ID,
      title: 'Year-End Meetup',
      description: 'Games and dinner',
      location: 'Clubhouse',
      startTime: expect.any(String),
      endTime: expect.any(String),
      rsvpDeadline: expect.any(String),
      maxAttendees: 25,
    });

    expect(result.updatePayload).not.toHaveProperty('groupId');
    expect(result.updatePayload.title).toBe('Year-End Meetup');
  });

  it('rejects missing or invalid required fields', () => {
    const result = validateEventForm(
      {
        ...baseValues,
        groupId: 'bad-uuid',
        title: '   ',
        startTime: '',
      },
      { mode: 'create', now: NOW },
    );

    expect(result.isValid).toBe(false);
    expect(result.errors.groupId).toBe('Group ID must be a valid UUID.');
    expect(result.errors.title).toBe('Event title is required.');
    expect(result.errors.startTime).toBe('Start date and time are required.');
  });

  it('rejects past startTime, endTime before startTime, rsvpDeadline after startTime, and invalid maxAttendees', () => {
    const result = validateEventForm(
      {
        ...baseValues,
        startTime: createLocalFutureInput(-2),
        endTime: createLocalFutureInput(-3),
        rsvpDeadline: createLocalFutureInput(-1),
        maxAttendees: '0',
      },
      { mode: 'edit', now: NOW },
    );

    expect(result.isValid).toBe(false);
    expect(result.errors.groupId).toBeUndefined();
    expect(result.errors.startTime).toBe(
      'Event start time must be in the future.',
    );
    expect(result.errors.endTime).toBe(
      'Event end time must be after its start time.',
    );
    expect(result.errors.rsvpDeadline).toBe(
      'RSVP deadline must be before the event start time.',
    );
    expect(result.errors.maxAttendees).toBe(
      'Maximum attendees must be at least 1.',
    );
  });

  it('enforces max lengths on title and location', () => {
    const result = validateEventForm(
      {
        ...baseValues,
        title: 'a'.repeat(256),
        location: 'b'.repeat(501),
        endTime: '',
        rsvpDeadline: '',
        maxAttendees: '',
      },
      { mode: 'create', now: NOW },
    );

    expect(result.isValid).toBe(false);
    expect(result.errors.title).toBe(
      'Event title must not exceed 255 characters.',
    );
    expect(result.errors.location).toBe(
      'Location must not exceed 500 characters.',
    );
  });
});
