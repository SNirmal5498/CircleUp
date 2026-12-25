import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { notificationsApi } from '../api/notificationsApi';
import { NotificationsPage } from '../pages/NotificationsPage';
import type {
  NotificationPreferencesResponse,
  NotificationResponse,
  PageResponse,
} from '../types/notificationTypes';

vi.mock('../api/notificationsApi', () => ({
  notificationsApi: {
    listNotifications: vi.fn(),
    getUnreadCount: vi.fn(),
    markAsRead: vi.fn(),
    markAllAsRead: vi.fn(),
    getPreferences: vi.fn(),
    updatePreferences: vi.fn(),
  },
}));

const SAMPLE_PREFS: NotificationPreferencesResponse = {
  userId: '11111111-1111-1111-1111-111111111111',
  inAppEnabled: true,
  groupEventsEnabled: true,
  expenseEventsEnabled: true,
  callEventsEnabled: true,
  reportEventsEnabled: true,
  updatedAt: '2026-12-24T06:00:00Z',
};

const SAMPLE_NOTIF: NotificationResponse = {
  id: '22222222-2222-2222-2222-222222222222',
  actorUserId: '33333333-3333-3333-3333-333333333333',
  type: 'GROUP_INVITATION',
  title: 'Group invitation',
  body: 'You were invited to Road Trip.',
  referenceType: 'INVITATION',
  referenceId: '44444444-4444-4444-4444-444444444444',
  groupId: '55555555-5555-5555-5555-555555555555',
  read: false,
  readAt: null,
  createdAt: '2026-12-24T06:00:00Z',
};

const EMPTY_PAGE: PageResponse<NotificationResponse> = {
  content: [],
  page: 0,
  size: 20,
  totalElements: 0,
  totalPages: 0,
  first: true,
  last: true,
};

function axiosStatus(status: number): AxiosError {
  return new AxiosError('err', 'ERR', undefined, undefined, {
    status,
    statusText: 'Error',
    headers: new AxiosHeaders(),
    config: { headers: new AxiosHeaders() },
    data: {},
  });
}

describe('NotificationsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(notificationsApi.getPreferences).mockResolvedValue(SAMPLE_PREFS);
  });

  it('renders empty state and unread count 0', async () => {
    vi.mocked(notificationsApi.listNotifications).mockResolvedValueOnce(EMPTY_PAGE);
    vi.mocked(notificationsApi.getUnreadCount).mockResolvedValueOnce({ unreadCount: 0 });

    render(<NotificationsPage />);

    expect(await screen.findByText('No notifications yet')).toBeInTheDocument();
    expect(screen.getByText('0 unread')).toBeInTheDocument();
  });

  it('lists notifications, marks one read, and updates preferences', async () => {
    vi.mocked(notificationsApi.listNotifications)
      .mockResolvedValueOnce({
        ...EMPTY_PAGE,
        content: [SAMPLE_NOTIF],
        totalElements: 1,
        totalPages: 1,
      })
      .mockResolvedValueOnce({
        ...EMPTY_PAGE,
        content: [{ ...SAMPLE_NOTIF, read: true, readAt: '2026-12-24T06:05:00Z' }],
        totalElements: 1,
        totalPages: 1,
      });
    vi.mocked(notificationsApi.getUnreadCount)
      .mockResolvedValueOnce({ unreadCount: 1 })
      .mockResolvedValueOnce({ unreadCount: 0 });
    vi.mocked(notificationsApi.markAsRead).mockResolvedValueOnce({
      ...SAMPLE_NOTIF,
      read: true,
    });
    vi.mocked(notificationsApi.updatePreferences).mockResolvedValueOnce({
      ...SAMPLE_PREFS,
      groupEventsEnabled: false,
    });

    render(<NotificationsPage />);

    expect(await screen.findByText('Group invitation')).toBeInTheDocument();
    expect(screen.getByText('1 unread')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Mark as read' }));
    await waitFor(() =>
      expect(notificationsApi.markAsRead).toHaveBeenCalledWith(SAMPLE_NOTIF.id),
    );
    expect(await screen.findByText('0 unread')).toBeInTheDocument();

    fireEvent.click(await screen.findByLabelText(/Group notifications/i));
    fireEvent.click(screen.getByRole('button', { name: 'Save Preferences' }));
    await waitFor(() =>
      expect(notificationsApi.updatePreferences).toHaveBeenCalledWith({
        inAppEnabled: true,
        groupEventsEnabled: false,
        expenseEventsEnabled: true,
        callEventsEnabled: true,
        reportEventsEnabled: true,
      }),
    );
    expect(await screen.findByText('Notification preferences saved.')).toBeInTheDocument();
  });

  it('shows error state and retries on API failure', async () => {
    vi.mocked(notificationsApi.listNotifications)
      .mockRejectedValueOnce(axiosStatus(500))
      .mockResolvedValueOnce(EMPTY_PAGE);
    vi.mocked(notificationsApi.getUnreadCount)
      .mockRejectedValueOnce(axiosStatus(500))
      .mockResolvedValueOnce({ unreadCount: 0 });

    render(<NotificationsPage />);

    expect(
      await screen.findByText('Unable to load notifications right now.'),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    expect(await screen.findByText('No notifications yet')).toBeInTheDocument();
  });
});
