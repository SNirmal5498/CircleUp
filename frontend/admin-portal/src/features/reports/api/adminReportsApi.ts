import { httpClient } from '../../../shared/api/httpClient';
import type {
  ModerationDecisionRequest,
  PageResponse,
  ReportResponse,
  ReportStatus,
  ReportTargetType,
} from '../types/reportTypes';

export interface ListReportsParams {
  status?: ReportStatus;
  targetType?: ReportTargetType;
  page?: number;
  size?: number;
}

export const adminReportsApi = {
  async listQueue(params: ListReportsParams = {}): Promise<PageResponse<ReportResponse>> {
    const query: Record<string, string | number> = {
      page: params.page ?? 0,
      size: params.size ?? 15,
    };
    if (params.status) query.status = params.status;
    if (params.targetType) query.targetType = params.targetType;
    const response = await httpClient.get<PageResponse<ReportResponse>>('/reports', {
      params: query,
    });
    return response.data;
  },

  async getReport(reportId: string): Promise<ReportResponse> {
    const response = await httpClient.get<ReportResponse>(`/reports/${reportId}`);
    return response.data;
  },

  async startReview(reportId: string): Promise<ReportResponse> {
    const response = await httpClient.post<ReportResponse>(`/reports/${reportId}/review`);
    return response.data;
  },

  async decideReport(
    reportId: string,
    payload: ModerationDecisionRequest,
  ): Promise<ReportResponse> {
    const response = await httpClient.post<ReportResponse>(
      `/reports/${reportId}/decision`,
      payload,
    );
    return response.data;
  },
};
