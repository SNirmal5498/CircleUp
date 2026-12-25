export type NotificationType =
  | 'GROUP_INVITATION'
  | 'GROUP_MEMBER_ADDED'
  | 'GROUP_MEMBER_REMOVED'
  | 'GROUP_ROLE_CHANGED'
  | 'EXPENSE_CREATED'
  | 'EXPENSE_UPDATED'
  | 'SETTLEMENT_RECORDED'
  | 'CALL_STARTED'
  | 'CALL_MISSED'
  | 'REPORT_SUBMITTED'
  | 'REPORT_DECISION';

export type NotificationReferenceType =
  | 'GROUP'
  | 'INVITATION'
  | 'EXPENSE'
  | 'SETTLEMENT'
  | 'CALL'
  | 'REPORT';

export interface NotificationResponse {
  id: string;
  actorUserId: string | null;
  type: NotificationType;
  title: string;
  body: string;
  referenceType: NotificationReferenceType | null;
  referenceId: string | null;
  groupId: string | null;
  read: boolean;
  readAt: string | null;
  createdAt: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface UnreadCountResponse {
  unreadCount: number;
}

export interface MarkAllReadResponse {
  updatedCount: number;
}

export interface NotificationPreferencesResponse {
  userId: string;
  inAppEnabled: boolean;
  groupEventsEnabled: boolean;
  expenseEventsEnabled: boolean;
  callEventsEnabled: boolean;
  reportEventsEnabled: boolean;
  updatedAt: string;
}

export interface UpdateNotificationPreferencesRequest {
  inAppEnabled: boolean;
  groupEventsEnabled: boolean;
  expenseEventsEnabled: boolean;
  callEventsEnabled: boolean;
  reportEventsEnabled: boolean;
}

export const NOTIFICATION_TYPE_LABELS: Record<NotificationType, string> = {
  GROUP_INVITATION: 'Group Invitation',
  GROUP_MEMBER_ADDED: 'Member Added',
  GROUP_MEMBER_REMOVED: 'Member Removed',
  GROUP_ROLE_CHANGED: 'Role Changed',
  EXPENSE_CREATED: 'New Expense',
  EXPENSE_UPDATED: 'Expense Updated',
  SETTLEMENT_RECORDED: 'Settlement',
  CALL_STARTED: 'Call Started',
  CALL_MISSED: 'Missed Call',
  REPORT_SUBMITTED: 'Report Submitted',
  REPORT_DECISION: 'Report Update',
};
