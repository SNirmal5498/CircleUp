import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { adminReportsApi } from '../api/adminReportsApi';
import { AdminReportsPage } from '../pages/AdminReportsPage';
import type { PageResponse, ReportResponse } from '../types/reportTypes';

vi.mock('../api/adminReportsApi', () => ({
  adminReportsApi: {
    listQueue: vi.fn(),
    getReport: vi.fn(),
    startReview: vi.fn(),
    decideReport: vi.fn(),
  },
}));

const SAMPLE: ReportResponse = {
  id: 'aaaa1111-1111-1111-1111-111111111111',
  reporterUserId: 'bbbb2222-2222-2222-2222-222222222222',
  targetType: 'GROUP',
  targetId: 'cccc3333-3333-3333-3333-333333333333',
  reason: 'HARASSMENT',
  description: 'Abusive group name',
  status: 'PENDING',
  assignedAdminId: null,
  resolutionNote: null,
  resolvedAt: null,
  resolvedByUserId: null,
  createdAt: '2026-12-23T12:00:00Z',
  updatedAt: '2026-12-23T12:00:00Z',
  moderationActions: [],
};

const PAGE: PageResponse<ReportResponse> = {
  content: [SAMPLE],
  page: 0,
  size: 15,
  totalElements: 1,
  totalPages: 1,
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

describe('AdminReportsPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('loads queue, opens details, resolves report with audit history', async () => {
    const resolved: ReportResponse = {
      ...SAMPLE,
      status: 'RESOLVED',
      resolutionNote: 'Reviewed and closed.',
      moderationActions: [
        {
          id: 'act-1',
          reportId: SAMPLE.id,
          actorUserId: 'admin-1111',
          actionType: 'RESOLVE',
          fromStatus: 'PENDING',
          toStatus: 'RESOLVED',
          note: 'Reviewed and closed.',
          createdAt: '2026-12-23T12:10:00Z',
        },
      ],
    };

    vi.mocked(adminReportsApi.listQueue).mockResolvedValue(PAGE);
    vi.mocked(adminReportsApi.getReport).mockResolvedValueOnce(SAMPLE);
    vi.mocked(adminReportsApi.decideReport).mockResolvedValueOnce(resolved);

    render(<AdminReportsPage />);
    expect(await screen.findByText(/GROUP · HARASSMENT/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'View details' }));
    expect(await screen.findByText('Abusive group name')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /^Resolve$/ }));
    fireEvent.change(screen.getByLabelText(/Resolution note/i), {
      target: { value: 'Reviewed and closed.' },
    });
    fireEvent.click(screen.getByRole('button', { name: /^Confirm Decision$/ }));

    expect(await screen.findByText('Report marked as Resolved.')).toBeInTheDocument();
    await waitFor(() => {
      const auditHeading = screen.getByRole('heading', { name: /^Audit History$/ });
      const auditList = auditHeading.parentElement?.querySelector('ul');
      expect(auditList).not.toBeNull();
      const scoped = within(auditList as HTMLUListElement);
      expect(scoped.getByText('RESOLVE', { exact: true })).toBeInTheDocument();
      expect(scoped.getByText(/PENDING → RESOLVED/)).toBeInTheDocument();
    });
  });

  it('shows forbidden message on 403', async () => {
    vi.mocked(adminReportsApi.listQueue).mockRejectedValueOnce(axiosStatus(403));
    render(<AdminReportsPage />);
    expect(await screen.findByText(/Administrator privileges are required/i)).toBeInTheDocument();
  });
});
