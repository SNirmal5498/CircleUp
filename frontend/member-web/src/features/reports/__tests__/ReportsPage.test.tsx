import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { reportsApi } from '../api/reportsApi';
import { ReportsPage } from '../pages/ReportsPage';
import type { PageResponse, ReportResponse } from '../types/reportTypes';

vi.mock('../api/reportsApi', () => ({
  reportsApi: {
    listMyReports: vi.fn(),
  },
}));

const SAMPLE_REPORT: ReportResponse = {
  id: '11111111-1111-1111-1111-111111111111',
  reporterUserId: '22222222-2222-2222-2222-222222222222',
  targetType: 'GROUP',
  targetId: '33333333-3333-3333-3333-333333333333',
  reason: 'SCAM_FRAUD',
  description: 'Suspicious payment request in group',
  status: 'UNDER_REVIEW',
  resolutionNote: 'Moderation team is investigating.',
  resolvedAt: null,
  createdAt: '2026-12-23T12:00:00Z',
  updatedAt: '2026-12-23T12:00:00Z',
};

const EMPTY_PAGE: PageResponse<ReportResponse> = {
  content: [],
  page: 0,
  size: 10,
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

describe('ReportsPage (My Reports)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders empty state without manual report creation form', async () => {
    vi.mocked(reportsApi.listMyReports).mockResolvedValueOnce(EMPTY_PAGE);
    render(<ReportsPage />);

    expect(await screen.findByText('No reports yet')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'My Reports' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Target ID')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Submit Report' })).not.toBeInTheDocument();
  });

  it('displays submitted report fields without exposing raw UUIDs', async () => {
    vi.mocked(reportsApi.listMyReports).mockResolvedValueOnce({
      ...EMPTY_PAGE,
      content: [SAMPLE_REPORT],
      totalElements: 1,
      totalPages: 1,
    });

    render(<ReportsPage />);

    expect(await screen.findByText('Group · Scam or fraud')).toBeInTheDocument();
    expect(screen.getByText('Under review')).toBeInTheDocument();
    expect(screen.getByText('Suspicious payment request in group')).toBeInTheDocument();
    expect(
      screen.getByText('Resolution note: Moderation team is investigating.'),
    ).toBeInTheDocument();
    expect(screen.queryByText(/11111111/)).not.toBeInTheDocument();
    expect(screen.queryByText(/33333333/)).not.toBeInTheDocument();
  });

  it('shows error state for API failures and supports refresh', async () => {
    vi.mocked(reportsApi.listMyReports)
      .mockRejectedValueOnce(axiosStatus(500))
      .mockResolvedValueOnce({
        ...EMPTY_PAGE,
        content: [SAMPLE_REPORT],
        totalElements: 1,
        totalPages: 1,
      });

    render(<ReportsPage />);

    expect(
      await screen.findByText('Unable to load your submitted reports right now.'),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Refresh' }));
    await waitFor(() =>
      expect(screen.getByText('Group · Scam or fraud')).toBeInTheDocument(),
    );
  });

  it('shows session-expired message on 401', async () => {
    vi.mocked(reportsApi.listMyReports).mockRejectedValueOnce(axiosStatus(401));
    render(<ReportsPage />);

    expect(
      await screen.findByText('Your session has expired. Please sign in again.'),
    ).toBeInTheDocument();
  });
});
