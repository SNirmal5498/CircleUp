import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { httpClient } from '../../../shared/api/httpClient';
import { InvitationsPage } from '../InvitationsPage';
import type { Invitation } from '../types';

vi.mock('../../../shared/api/httpClient', () => ({
  httpClient: {
    get: vi.fn(),
    post: vi.fn(),
  },
}));

const mockedGet = vi.mocked(httpClient.get);
const mockedPost = vi.mocked(httpClient.post);

function invitation(overrides: Partial<Invitation> = {}): Invitation {
  return {
    invitationId: 'i1',
    groupId: 'g1',
    inviteeUserId: 'user-1',
    invitedByUserId: 'owner-9',
    status: 'PENDING',
    createdAt: '2026-12-18T04:00:00Z',
    ...overrides,
  };
}

function resolvedWith<T>(data: T): AxiosResponse<T> {
  return { data } as AxiosResponse<T>;
}

describe('InvitationsPage', () => {
  beforeEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
  });

  it('renders provided invitations with group references and status', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(invitation()));
    mockedGet.mockResolvedValueOnce(
      resolvedWith(invitation({ invitationId: 'i2', groupId: 'g2', status: 'PENDING' })),
    );

    render(<InvitationsPage invitationIds={['i1', 'i2']} actingUserId="user-1" />);

    expect(await screen.findByText('Group g1')).toBeInTheDocument();
    expect(screen.getByText('Group g2')).toBeInTheDocument();
    expect(screen.getAllByText('Invited by owner-9').length).toBe(2);
    expect(screen.getAllByText('PENDING').length).toBe(2);
  });

  it('accepts an invitation through the API and reflects the accepted status', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(invitation()));
    mockedGet.mockResolvedValueOnce(
      resolvedWith(invitation({ invitationId: 'i2', groupId: 'g2' })),
    );
    mockedPost.mockResolvedValueOnce(resolvedWith(invitation({ status: 'ACCEPTED' })));

    render(<InvitationsPage invitationIds={['i1', 'i2']} actingUserId="user-1" />);

    fireEvent.click(
      await screen.findByRole('button', { name: 'Accept invitation for group g1' }),
    );

    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith('/invitations/i1/accept', {
        actingUserId: 'user-1',
      });
    });

    expect(await screen.findByText('Invitation accepted. You are now a member of the group.')).toBeInTheDocument();
    expect(screen.getByText('ACCEPTED')).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Accept invitation for group g1' }),
    ).not.toBeInTheDocument();
  });

  it('keeps action buttons disabled while an action request is in flight', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(invitation()));

    let resolvePost: (value: AxiosResponse<Invitation>) => void = () => {};
    mockedPost.mockImplementationOnce(
      () =>
        new Promise<AxiosResponse<Invitation>>((resolve) => {
          resolvePost = resolve;
        }),
    );

    render(<InvitationsPage invitationIds={['i1']} actingUserId="user-1" />);

    fireEvent.click(
      await screen.findByRole('button', { name: 'Reject invitation for group g1' }),
    );

    const acceptButton = screen.getByRole('button', { name: 'Accept invitation for group g1' });
    expect(acceptButton).toBeDisabled();
    expect(
      screen.getByRole('button', { name: 'Reject invitation for group g1' }),
    ).toBeDisabled();

    resolvePost(resolvedWith(invitation({ status: 'DECLINED' })));

    await waitFor(() => {
      expect(screen.getByText('DECLINED')).toBeInTheDocument();
    });
    expect(
      screen.queryByRole('button', { name: 'Accept invitation for group g1' }),
    ).not.toBeInTheDocument();
  });

  it('shows a per-invitation error notice when one invitation cannot be loaded', async () => {
    mockedGet.mockRejectedValueOnce(new Error('Unable to reach the server.'));
    mockedGet.mockResolvedValueOnce(
      resolvedWith(invitation({ invitationId: 'i2', groupId: 'g2' })),
    );

    render(<InvitationsPage invitationIds={['i1', 'i2']} actingUserId="user-1" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Invitation i1 unavailable');
    });
    expect(await screen.findByText('Group g2')).toBeInTheDocument();
  });

  it('automatically lists invitations for the signed-in user when no ids are provided', async () => {
    mockedGet.mockResolvedValueOnce(
      resolvedWith([invitation({ invitationId: 'i10', groupId: 'g10' })]),
    );

    render(<InvitationsPage invitationIds={[]} actingUserId="user-1" />);

    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalledWith('/invitations', {
        params: { inviteeUserId: 'user-1' },
      });
    });
    expect(await screen.findByText('Group g10')).toBeInTheDocument();
  });

  it('renders an empty state when automatic listing returns no invitations', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith([]));

    render(<InvitationsPage invitationIds={[]} actingUserId="user-1" />);

    await waitFor(() => {
      expect(screen.getByText('No invitations yet')).toBeInTheDocument();
    });
  });
});
