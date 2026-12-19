import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { httpClient } from '../../../shared/api/httpClient';
import { GroupsPage } from '../GroupsPage';
import type { GroupDetails, GroupSummary } from '../types';

vi.mock('../../../shared/api/httpClient', () => ({
  httpClient: {
    get: vi.fn(),
    post: vi.fn(),
  },
}));

const mockedGet = vi.mocked(httpClient.get);
const mockedPost = vi.mocked(httpClient.post);

function summary(overrides: Partial<GroupSummary> = {}): GroupSummary {
  return {
    groupId: 'g1',
    name: 'Hiking Club',
    description: 'Weekend hikes',
    createdByUserId: 'user-1',
    createdAt: '2026-12-18T04:00:00Z',
    ...overrides,
  };
}

function details(overrides: Partial<GroupDetails> = {}): GroupDetails {
  return {
    groupId: 'g1',
    name: 'Hiking Club',
    description: 'Weekend hikes',
    createdByUserId: 'user-1',
    createdAt: '2026-12-18T04:00:00Z',
    members: [
      { userId: 'user-1', role: 'OWNER', memberSince: '2026-12-18T04:00:00Z' },
      { userId: 'user-2', role: 'MEMBER', memberSince: '2026-12-18T05:00:00Z' },
    ],
    ...overrides,
  };
}

function resolvedWith<T>(data: T): AxiosResponse<T> {
  return { data } as AxiosResponse<T>;
}

describe('GroupsPage', () => {
  beforeEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
  });

  it('loads the member groups list and renders group names', async () => {
    mockedGet.mockResolvedValueOnce(
      resolvedWith([summary(), summary({ groupId: 'g2', name: 'Book Circle' })]),
    );

    render(<GroupsPage memberUserId="user-1" />);

    expect(mockedGet).toHaveBeenCalledWith('/groups', { params: { memberUserId: 'user-1' } });

    expect(await screen.findByText('Hiking Club')).toBeInTheDocument();
    expect(screen.getByText('Book Circle')).toBeInTheDocument();
  });

  it('shows a danger notice when loading the list fails', async () => {
    mockedGet.mockRejectedValueOnce(new Error('Unable to reach the server.'));

    render(<GroupsPage memberUserId="user-1" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Groups unavailable');
    });
    expect(screen.getByText('Unable to reach the server.')).toBeInTheDocument();
  });

  it('shows an honest empty state when the member has no groups', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith([]));

    render(<GroupsPage memberUserId="user-1" />);

    expect(await screen.findByText('No groups yet')).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Create your first group' }),
    ).toBeInTheDocument();
  });

  it('fetches and displays group details with members when a group is selected', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith([summary()]));
    mockedGet.mockResolvedValueOnce(resolvedWith(details()));

    render(<GroupsPage memberUserId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: /Hiking Club/ }));

    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalledWith('/groups/g1');
    });

    expect(await screen.findByText('user-2')).toBeInTheDocument();
    expect(screen.getAllByText('OWNER').length).toBeGreaterThan(0);
    expect(screen.getByText('2 members')).toBeInTheDocument();
  });

  it('creates a group through the API, refreshes the list, and shows success feedback', async () => {
    const created = details({ groupId: 'g3', name: 'New Crew' });
    mockedGet.mockResolvedValueOnce(resolvedWith([summary()]));
    mockedPost.mockResolvedValueOnce(resolvedWith(created));
    mockedGet.mockResolvedValueOnce(
      resolvedWith([summary(), summary({ groupId: 'g3', name: 'New Crew' })]),
    );

    render(<GroupsPage memberUserId="user-1" />);

    await screen.findByText('Hiking Club');

    fireEvent.click(screen.getByRole('button', { name: 'New group' }));

    const nameInput = screen.getByLabelText('Group name');
    fireEvent.change(nameInput, { target: { value: 'New Crew' } });
    fireEvent.click(screen.getByRole('button', { name: 'Create group' }));

    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith('/groups', {
        name: 'New Crew',
        description: undefined,
        createdByUserId: 'user-1',
      });
    });

    expect(await screen.findByText(/"New Crew" was created/)).toBeInTheDocument();
    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalledTimes(2);
    });
    expect(await screen.findByText('user-2')).toBeInTheDocument();
  });

  it('blocks submit with an inline message when the group name is blank', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith([summary()]));

    render(<GroupsPage memberUserId="user-1" />);

    await screen.findByText('Hiking Club');

    fireEvent.click(screen.getByRole('button', { name: 'New group' }));
    fireEvent.click(screen.getByRole('button', { name: 'Create group' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Group name is required.');
    expect(mockedPost).not.toHaveBeenCalled();
  });
});
