import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../app/providers/AuthProvider';
import { ApiClientError } from '../../../shared/api/apiError';
import { eventApi } from '../api/eventApi';
import { EventsPage } from '../pages/EventsPage';
import type {
  EventResponse,
  EventRsvpResponse,
  EventSummaryResponse,
} from '../types/event';
import { formatIsoToLocalDateTimeInput } from '../utils/datetime';

const GROUP_ID = '11111111-1111-4111-8111-111111111111';
const USER_1 = '22222222-2222-4222-8222-222222222222';
const USER_2 = '33333333-3333-4333-8333-333333333333';
const EVENT_ID = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';

const FUTURE_START = new Date(Date.now() + 48 * 60 * 60 * 1000).toISOString();
const FUTURE_END = new Date(Date.now() + 51 * 60 * 60 * 1000).toISOString();
const FUTURE_DEADLINE = new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString();

const MEMBERS = [
  { id: USER_1, label: 'Asha', role: 'OWNER' },
  { id: USER_2, label: 'Rohan', role: 'MEMBER' },
];

const SAMPLE_SUMMARY: EventSummaryResponse = {
  id: EVENT_ID,
  groupId: GROUP_ID,
  title: 'Board Game Evening',
  location: 'Community Lounge',
  startTime: FUTURE_START,
  endTime: FUTURE_END,
  maxAttendees: 10,
  status: 'SCHEDULED',
};

const SAMPLE_EVENT: EventResponse = {
  id: EVENT_ID,
  groupId: GROUP_ID,
  title: 'Board Game Evening',
  description: 'Bring Catan or Uno!',
  location: 'Community Lounge',
  startTime: FUTURE_START,
  endTime: FUTURE_END,
  rsvpDeadline: FUTURE_DEADLINE,
  maxAttendees: 10,
  createdByUserId: USER_1,
  status: 'SCHEDULED',
  createdAt: '2026-12-20T10:00:00Z',
  updatedAt: '2026-12-20T10:00:00Z',
};

const SAMPLE_RSVP_USER_1: EventRsvpResponse = {
  id: 'rrrrrrrr-1111-4111-8111-111111111111',
  eventId: EVENT_ID,
  userId: USER_1,
  status: 'GOING',
  createdAt: '2026-12-21T09:00:00Z',
  updatedAt: '2026-12-21T09:00:00Z',
};

const SAMPLE_RSVP_USER_2: EventRsvpResponse = {
  id: 'rrrrrrrr-2222-4222-8222-222222222222',
  eventId: EVENT_ID,
  userId: USER_2,
  status: 'MAYBE',
  createdAt: '2026-12-21T10:00:00Z',
  updatedAt: '2026-12-21T10:00:00Z',
};

function renderEventsPage(props?: {
  groupId?: string;
  authenticatedUserId?: string;
  passMembers?: boolean;
}) {
  const initialSession = props?.authenticatedUserId
    ? {
        accessToken: 'jwt-token-123',
        user: {
          id: props.authenticatedUserId,
          email: 'member@circleup.test',
          roles: ['ROLE_USER'],
        },
      }
    : null;

  return render(
    <MemoryRouter>
      <AuthProvider initialSession={initialSession}>
        <EventsPage
          groupId={props?.groupId}
          members={props?.passMembers === false ? undefined : MEMBERS}
          currentUserId={props?.authenticatedUserId ? undefined : USER_1}
        />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('EventsPage', () => {
  beforeEach(() => {
    vi.spyOn(eventApi, 'listGroupsForMember').mockResolvedValue([]);
    vi.spyOn(eventApi, 'getGroupDetails').mockResolvedValue({
      groupId: GROUP_ID,
      name: 'Weekend Crew',
      description: null,
      createdByUserId: USER_1,
      createdAt: null,
      members: [
        { userId: USER_1, role: 'OWNER', memberSince: null },
        { userId: USER_2, role: 'MEMBER', memberSince: null },
      ],
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('shows empty state before group selection, loads empty list for UUID, and handles Group Service fallback gracefully', async () => {
    vi.spyOn(eventApi, 'listGroupsForMember').mockRejectedValueOnce(
      new ApiClientError({
        status: 503,
        message: 'Group Service unavailable',
      }),
    );
    const listSpy = vi.spyOn(eventApi, 'listByGroup').mockResolvedValueOnce([]);

    renderEventsPage({ authenticatedUserId: USER_1, passMembers: false });

    expect(
      screen.getByRole('heading', { name: 'No group selected' }),
    ).toBeInTheDocument();

    expect(
      await screen.findByText(/Group directory is currently unavailable/i),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Group ID \(UUID\)/i), {
      target: { value: 'invalid-id' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Load Group Events' }));
    expect(
      screen.getByText('Group ID must be a valid UUID.'),
    ).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/Group ID \(UUID\)/i), {
      target: { value: GROUP_ID },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Load Group Events' }));

    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledWith(GROUP_ID);
    });
    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: 'No events scheduled yet' }),
      ).toBeInTheDocument();
    });
  });

  it('loads user groups from Group Service and surfaces event list API error state', async () => {
    vi.spyOn(eventApi, 'listGroupsForMember').mockResolvedValueOnce([
      {
        groupId: GROUP_ID,
        name: 'Weekend Crew',
        description: 'Social events',
        createdByUserId: USER_1,
        createdAt: null,
      },
    ]);
    vi.spyOn(eventApi, 'listByGroup').mockRejectedValueOnce(
      new ApiClientError({
        status: 403,
        message: 'User is not a member of this group.',
      }),
    );

    renderEventsPage({ authenticatedUserId: USER_1, passMembers: false });

    const select = await screen.findByLabelText('Select Group');
    fireEvent.change(select, { target: { value: GROUP_ID } });

    expect(
      await screen.findByText('User is not a member of this group.'),
    ).toBeInTheDocument();
  });

  it('validates and creates an event and refreshes the group events list', async () => {
    const listSpy = vi
      .spyOn(eventApi, 'listByGroup')
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([SAMPLE_SUMMARY]);
    const createSpy = vi
      .spyOn(eventApi, 'create')
      .mockResolvedValueOnce(SAMPLE_EVENT);

    renderEventsPage({ groupId: GROUP_ID });

    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: 'No events scheduled yet' }),
      ).toBeInTheDocument();
    });

    fireEvent.click(screen.getAllByRole('button', { name: 'Create Event' })[0]);
    const dialog = screen.getByRole('dialog');

    fireEvent.click(
      within(dialog).getByRole('button', { name: 'Create Event' }),
    );
    expect(createSpy).not.toHaveBeenCalled();
    expect(
      within(dialog).getByText('Event title is required.'),
    ).toBeInTheDocument();
    expect(
      within(dialog).getByText('Start date and time are required.'),
    ).toBeInTheDocument();

    fireEvent.change(within(dialog).getByLabelText(/Event Title/i), {
      target: { value: 'Board Game Evening' },
    });
    fireEvent.change(within(dialog).getByLabelText(/Start Date & Time/i), {
      target: { value: formatIsoToLocalDateTimeInput(FUTURE_START) },
    });
    fireEvent.change(within(dialog).getByLabelText(/End Date & Time/i), {
      target: { value: formatIsoToLocalDateTimeInput(FUTURE_END) },
    });
    fireEvent.change(within(dialog).getByLabelText(/RSVP Deadline/i), {
      target: { value: formatIsoToLocalDateTimeInput(FUTURE_DEADLINE) },
    });
    fireEvent.change(within(dialog).getByLabelText(/Maximum Attendees/i), {
      target: { value: '10' },
    });
    fireEvent.change(within(dialog).getByLabelText(/^Location/i), {
      target: { value: 'Community Lounge' },
    });
    fireEvent.change(within(dialog).getByLabelText(/Description/i), {
      target: { value: 'Bring Catan or Uno!' },
    });

    fireEvent.click(
      within(dialog).getByRole('button', { name: 'Create Event' }),
    );

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          groupId: GROUP_ID,
          title: 'Board Game Evening',
          location: 'Community Lounge',
          description: 'Bring Catan or Uno!',
          maxAttendees: 10,
        }),
      );
    });
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledTimes(2);
    });
    expect(await screen.findByText('Board Game Evening')).toBeInTheDocument();
    expect(screen.getByTestId('upcoming-events-count')).toHaveTextContent('1');
  });

  it('opens event details, loads RSVPs, submits RSVP, and filters participants list', async () => {
    vi.spyOn(eventApi, 'listByGroup').mockResolvedValue([SAMPLE_SUMMARY]);
    vi.spyOn(eventApi, 'getById').mockResolvedValue(SAMPLE_EVENT);
    vi.spyOn(eventApi, 'getMyRsvp').mockResolvedValueOnce(null);
    vi.spyOn(eventApi, 'listRsvps')
      .mockResolvedValueOnce([SAMPLE_RSVP_USER_2])
      .mockResolvedValueOnce([SAMPLE_RSVP_USER_1, SAMPLE_RSVP_USER_2]);
    const submitRsvpSpy = vi
      .spyOn(eventApi, 'submitRsvp')
      .mockResolvedValueOnce(SAMPLE_RSVP_USER_1);

    renderEventsPage({ groupId: GROUP_ID });

    fireEvent.click(await screen.findByRole('button', { name: 'View & RSVP' }));
    const dialog = await screen.findByRole('dialog');

    await waitFor(() => {
      expect(
        within(dialog).getByText('Bring Catan or Uno!'),
      ).toBeInTheDocument();
    });
    expect(
      within(dialog).getByText('You have not responded to this event yet.'),
    ).toBeInTheDocument();
    expect(within(dialog).getByText('Rohan')).toBeInTheDocument();

    fireEvent.click(within(dialog).getByRole('button', { name: 'Going' }));

    await waitFor(() => {
      expect(submitRsvpSpy).toHaveBeenCalledWith(EVENT_ID, { status: 'GOING' });
    });

    const rsvpListBeforeFilter = await waitFor(() =>
      within(dialog).getByRole('list', { name: 'RSVP participants list' }),
    );
    await waitFor(() => {
      expect(within(rsvpListBeforeFilter).getByText('Asha')).toBeInTheDocument();
    });

    const listTabBar = within(dialog).getByRole('tablist', {
      name: 'Filter RSVP participants',
    });
    fireEvent.click(within(listTabBar).getByRole('tab', { name: /Maybe/i }));
    const rsvpList = within(dialog).getByRole('list', {
      name: 'RSVP participants list',
    });
    expect(within(rsvpList).queryByText('Asha')).not.toBeInTheDocument();
    expect(within(rsvpList).getByText('Rohan')).toBeInTheDocument();
  });

  it('edits and cancels an event and disables RSVP on cancelled events', async () => {
    const cancelledSummary: EventSummaryResponse = {
      ...SAMPLE_SUMMARY,
      title: 'Updated Board Game Night',
      status: 'CANCELLED',
    };
    const cancelledEvent: EventResponse = {
      ...SAMPLE_EVENT,
      title: 'Updated Board Game Night',
      status: 'CANCELLED',
    };

    const listSpy = vi
      .spyOn(eventApi, 'listByGroup')
      .mockResolvedValueOnce([SAMPLE_SUMMARY])
      .mockResolvedValueOnce([
        { ...SAMPLE_SUMMARY, title: 'Updated Board Game Night' },
      ])
      .mockResolvedValueOnce([cancelledSummary]);
    vi.spyOn(eventApi, 'getById')
      .mockResolvedValueOnce(SAMPLE_EVENT)
      .mockResolvedValueOnce(cancelledEvent);
    const updateSpy = vi
      .spyOn(eventApi, 'update')
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 400,
          message: 'Request validation failed.',
          details: [{ field: 'title', message: 'Invalid title' }],
        }),
      )
      .mockResolvedValueOnce({
        ...SAMPLE_EVENT,
        title: 'Updated Board Game Night',
      });
    const cancelSpy = vi
      .spyOn(eventApi, 'cancel')
      .mockResolvedValueOnce(cancelledEvent);
    vi.spyOn(eventApi, 'listRsvps').mockResolvedValue([]);
    vi.spyOn(eventApi, 'getMyRsvp').mockResolvedValue(null);

    renderEventsPage({ groupId: GROUP_ID });

    fireEvent.click(await screen.findByRole('button', { name: 'Edit' }));
    const editDialog = await screen.findByRole('dialog');
    await waitFor(() => {
      expect(within(editDialog).getByLabelText(/Event Title/i)).toHaveValue(
        'Board Game Evening',
      );
    });

    fireEvent.click(
      within(editDialog).getByRole('button', { name: 'Save Changes' }),
    );
    await waitFor(() => {
      expect(
        within(editDialog).getByText(/Request validation failed\./i),
      ).toBeInTheDocument();
    });

    fireEvent.change(within(editDialog).getByLabelText(/Event Title/i), {
      target: { value: 'Updated Board Game Night' },
    });
    fireEvent.click(
      within(editDialog).getByRole('button', { name: 'Save Changes' }),
    );

    await waitFor(() => {
      expect(updateSpy).toHaveBeenCalledTimes(2);
    });

    fireEvent.click(await screen.findByRole('button', { name: 'Cancel Event' }));
    const cancelDialog = screen.getByRole('dialog');
    fireEvent.click(
      within(cancelDialog).getByRole('button', {
        name: 'Confirm Cancel Event',
      }),
    );

    await waitFor(() => {
      expect(cancelSpy).toHaveBeenCalledWith(EVENT_ID);
    });
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledTimes(3);
    });
    expect(await screen.findByText('CANCELLED')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'View & RSVP' }));
    const detailsDialog = await screen.findByRole('dialog');
    await waitFor(() => {
      expect(
        within(detailsDialog).getByText(/event has been cancelled/i),
      ).toBeInTheDocument();
    });
    expect(
      within(detailsDialog).getByRole('button', { name: 'Going' }),
    ).toBeDisabled();
  });
});
