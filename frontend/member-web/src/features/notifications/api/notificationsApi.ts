import { httpClient } from '../../../shared/api/httpClient';
import type {
  MarkAllReadResponse,
  NotificationPreferencesResponse,
  NotificationResponse,
  PageResponse,
  UnreadCountResponse,
  UpdateNotificationPreferencesRequest,
} from '../types/notificationTypes';

export const notificationsApi = {
  async listNotifications(params: {
    unreadOnly?: boolean;
    page?: number;
    size?: number;
  } = {}): Promise<PageResponse<NotificationResponse>> {
    const response = await httpClient.get<PageResponse<NotificationResponse>>('/notifications', {
      params: {
        unreadOnly: params.unreadOnly ?? false,
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
    });
    return response.data;
  },

  async getUnreadCount(): Promise<UnreadCountResponse> {
    const response = await httpClient.get<UnreadCountResponse>('/notifications/unread-count');
    return response.data;
  },

  async markAsRead(id: string): Promise<NotificationResponse> {
    const response = await httpClient.patch<NotificationResponse>(`/notifications/${id}/read`);
    return response.data;
  },

  async markAllAsRead(): Promise<MarkAllReadResponse> {
    const response = await httpClient.post<MarkAllReadResponse>('/notifications/read-all');
    return response.data;
  },

  async getPreferences(): Promise<NotificationPreferencesResponse> {
    const response = await httpClient.get<NotificationPreferencesResponse>(
      '/notifications/preferences',
    );
    return response.data;
  },

  async updatePreferences(
    payload: UpdateNotificationPreferencesRequest,
  ): Promise<NotificationPreferencesResponse> {
    const response = await httpClient.put<NotificationPreferencesResponse>(
      '/notifications/preferences',
      payload,
    );
    return response.data;
  },
};
