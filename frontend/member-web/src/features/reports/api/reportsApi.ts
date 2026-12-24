import { httpClient } from '../../../shared/api/httpClient';
import type {
  CreateReportRequest,
  PageResponse,
  ReportResponse,
} from '../types/reportTypes';

export const reportsApi = {
  async createReport(payload: CreateReportRequest): Promise<ReportResponse> {
    const response = await httpClient.post<ReportResponse>('/reports', payload);
    return response.data;
  },

  async listMyReports(page = 0, size = 10): Promise<PageResponse<ReportResponse>> {
    const response = await httpClient.get<PageResponse<ReportResponse>>('/reports/me', {
      params: { page, size },
    });
    return response.data;
  },
};
