import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { AxiosError, AxiosHeaders } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { reportsApi } from '../api/reportsApi';
import { ReportModal } from '../components/ReportModal';
import type { ReportResponse } from '../types/reportTypes';

vi.mock('../api/reportsApi', () => ({
  reportsApi: {
    createReport: vi.fn(),
  },
}));

const GROUP_UUID = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa';
const USER_UUID = 'bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb';

const SAMPLE_RESPONSE: ReportResponse = {
  id: '11111111-1111-1111-1111-111111111111',
  reporterUserId: '22222222-2222-2222-2222-222222222222',
  targetType: 'GROUP',
  targetId: GROUP_UUID,
  reason: 'HARASSMENT',
  description: 'Hostile messages',
  status: 'PENDING',
  resolutionNote: null,
  resolvedAt: null,
  createdAt: '2026-12-23T12:00:00Z',
  updatedAt: '2026-12-23T12:00:00Z',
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

describe('ReportModal', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('submits a group report automatically using the provided group UUID without displaying it', async () => {
    vi.mocked(reportsApi.createReport).mockResolvedValueOnce(SAMPLE_RESPONSE);
    const onClose = vi.fn();

    render(
      <ReportModal
        targetType="GROUP"
        targetId={GROUP_UUID}
        targetLabel="Ooty Trip"
        onClose={onClose}
      />,
    );

    expect(screen.getByRole('heading', { name: 'Report Group' })).toBeInTheDocument();
    expect(screen.getByText('Ooty Trip')).toBeInTheDocument();
    expect(screen.queryByText(GROUP_UUID)).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Reason'), {
      target: { value: 'HARASSMENT' },
    });
    fireEvent.change(screen.getByLabelText('Details (optional)'), {
      target: { value: 'Hostile messages' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Submit Report' }));

    await waitFor(() => {
      expect(reportsApi.createReport).toHaveBeenCalledWith({
        targetType: 'GROUP',
        targetId: GROUP_UUID,
        reason: 'HARASSMENT',
        description: 'Hostile messages',
      });
    });

    expect(await screen.findByText('Report submitted')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Done' }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('submits a user report and prevents duplicate submission while in flight', async () => {
    let resolveRequest: ((value: ReportResponse) => void) | undefined;
    vi.mocked(reportsApi.createReport).mockImplementationOnce(
      () =>
        new Promise<ReportResponse>((resolve) => {
          resolveRequest = resolve;
        }),
    );

    render(
      <ReportModal
        targetType="USER"
        targetId={USER_UUID}
        targetLabel="Asha Rao"
        onClose={vi.fn()}
      />,
    );

    expect(screen.getByRole('heading', { name: 'Report User' })).toBeInTheDocument();
    expect(screen.getByText('Asha Rao')).toBeInTheDocument();
    expect(screen.queryByText(USER_UUID)).not.toBeInTheDocument();

    const submitButton = screen.getByRole('button', { name: 'Submit Report' });
    fireEvent.click(submitButton);
    fireEvent.click(submitButton);

    await waitFor(() => expect(submitButton).toBeDisabled());
    expect(reportsApi.createReport).toHaveBeenCalledTimes(1);
    expect(reportsApi.createReport).toHaveBeenCalledWith({
      targetType: 'USER',
      targetId: USER_UUID,
      reason: 'SPAM',
      description: undefined,
    });

    resolveRequest?.({ ...SAMPLE_RESPONSE, targetType: 'USER', targetId: USER_UUID });
    expect(await screen.findByText('Report submitted')).toBeInTheDocument();
  });

  it('displays clear 409 duplicate and 429 rate-limit messages', async () => {
    vi.mocked(reportsApi.createReport)
      .mockRejectedValueOnce(axiosStatus(409))
      .mockRejectedValueOnce(axiosStatus(429));

    render(
      <ReportModal
        targetType="USER"
        targetId={USER_UUID}
        targetLabel="Asha Rao"
        onClose={vi.fn()}
      />,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Submit Report' }));
    expect(
      await screen.findByText('You already have an open report for this target.'),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Submit Report' }));
    expect(await screen.findByText(/too many reports recently/i)).toBeInTheDocument();
  });
});
