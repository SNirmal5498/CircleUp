export type ReportTargetType = 'USER' | 'GROUP';

export type ReportReason =
  | 'SPAM'
  | 'HARASSMENT'
  | 'INAPPROPRIATE_CONTENT'
  | 'SCAM_FRAUD'
  | 'IMPERSONATION'
  | 'OTHER';

export type ReportStatus = 'PENDING' | 'UNDER_REVIEW' | 'RESOLVED' | 'REJECTED';

export type ModerationActionType = 'START_REVIEW' | 'RESOLVE' | 'REJECT';

export interface ModerationActionResponse {
  id: string;
  reportId: string;
  actorUserId: string;
  actionType: ModerationActionType;
  fromStatus: ReportStatus | null;
  toStatus: ReportStatus;
  note: string | null;
  createdAt: string;
}

export interface ReportResponse {
  id: string;
  reporterUserId: string;
  targetType: ReportTargetType;
  targetId: string;
  reason: ReportReason;
  description: string | null;
  status: ReportStatus;
  assignedAdminId: string | null;
  resolutionNote: string | null;
  resolvedAt: string | null;
  resolvedByUserId: string | null;
  createdAt: string;
  updatedAt: string;
  moderationActions: ModerationActionResponse[];
}

export interface ModerationDecisionRequest {
  decision: 'RESOLVED' | 'REJECTED';
  resolutionNote: string;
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

export const REPORT_STATUS_OPTIONS: Array<{ value: '' | ReportStatus; label: string }> = [
  { value: '', label: 'All statuses' },
  { value: 'PENDING', label: 'Pending' },
  { value: 'UNDER_REVIEW', label: 'Under review' },
  { value: 'RESOLVED', label: 'Resolved' },
  { value: 'REJECTED', label: 'Rejected' },
];

export const REPORT_TARGET_OPTIONS: Array<{ value: '' | ReportTargetType; label: string }> = [
  { value: '', label: 'All targets' },
  { value: 'USER', label: 'User' },
  { value: 'GROUP', label: 'Group' },
];

export const REPORT_STATUS_LABELS: Record<ReportStatus, string> = {
  PENDING: 'Pending',
  UNDER_REVIEW: 'Under review',
  RESOLVED: 'Resolved',
  REJECTED: 'Rejected',
};
