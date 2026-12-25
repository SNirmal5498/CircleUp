import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { httpClient } from '../../../shared/api/httpClient';
import { GroupsPage } from '../GroupsPage';
import { clearMemberProfileCache } from '../utils/memberProfiles';
import type { GroupDetails, GroupSummary } from '../types';

vi.mock('../../../shared/api/httpClient', () => ({
  httpClient: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}));

const mockedGet = vi.mocked(httpClient.get);
const mockedPost = vi.mocked(httpClient.post);
const mockedPut = vi.mocked(httpClient.put);
const mockedPatch = vi.mocked(httpClient.patch);
const mockedDelete = vi.mocked(httpClient.delete);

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
    clearMemberProfileCache();
    mockedGet.mockReset();
    mockedPost.mockReset();
    mockedPut.mockReset();
    mockedPatch.mockReset();
    mockedDelete.mockReset();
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

  it('resolves member profiles to display names, emails, initials, and role badges', async () => {
    const ownerUuid = 'd7298c36-1300-477b-a264-8150dcaa7c28';
    const memberUuid = 'a1b2c3d4-5678-4abc-9def-1234567890ab';

    mockedPost.mockImplementation((url) => {
      if (url === '/users/batch') {
        return Promise.resolve(
          resolvedWith([
            {
              userId: ownerUuid,
              fullName: 'Nirmal Kumar',
              email: 'nirmal@circleup.test',
              profileImage: null,
            },
            {
              userId: memberUuid,
              fullName: 'Asha Rao',
              email: 'asha@circleup.test',
              profileImage: null,
            },
          ]),
        );
      }
      return Promise.reject(new Error(`Unexpected POST ${url}`));
    });

    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        return Promise.resolve(resolvedWith([summary()]));
      }
      if (url === '/groups/g1') {
        return Promise.resolve(
          resolvedWith(
            details({
              createdByUserId: ownerUuid,
              members: [
                { userId: ownerUuid, role: 'OWNER', memberSince: '2026-12-18T04:00:00Z' },
                { userId: memberUuid, role: 'MEMBER', memberSince: '2026-12-18T05:00:00Z' },
              ],
            }),
          ),
        );
      }
      return Promise.reject(new Error(`Unexpected GET ${url}`));
    });

    render(<GroupsPage memberUserId={ownerUuid} />);

    fireEvent.click(await screen.findByRole('button', { name: /Hiking Club/ }));

    expect(await screen.findByText('Nirmal Kumar')).toBeInTheDocument();
    expect(screen.getByText('nirmal@circleup.test')).toBeInTheDocument();
    expect(screen.getByText('NK')).toBeInTheDocument();
    expect(screen.getByText('Asha Rao')).toBeInTheDocument();
    expect(screen.getByText('asha@circleup.test')).toBeInTheDocument();
    expect(screen.getByText('AR')).toBeInTheDocument();
    expect(screen.queryByText(ownerUuid)).not.toBeInTheDocument();
    expect(screen.queryByText(memberUuid)).not.toBeInTheDocument();
    expect(screen.getAllByText('OWNER').length).toBeGreaterThan(0);
    expect(screen.getByText('2 members')).toBeInTheDocument();
  });

  it('uses a friendly shortened fallback when profile lookup fails', async () => {
    const ownerUuid = 'd7298c36-1300-477b-a264-8150dcaa7c28';

    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        return Promise.resolve(resolvedWith([summary()]));
      }
      if (url === '/groups/g1') {
        return Promise.resolve(
          resolvedWith(
            details({
              createdByUserId: ownerUuid,
              members: [
                { userId: ownerUuid, role: 'OWNER', memberSince: '2026-12-18T04:00:00Z' },
              ],
            }),
          ),
        );
      }
      return Promise.reject(new Error('Profile not found'));
    });

    render(<GroupsPage memberUserId={ownerUuid} />);

    fireEvent.click(await screen.findByRole('button', { name: /Hiking Club/ }));

    expect(await screen.findByText('Member d7298c36')).toBeInTheDocument();
    expect(screen.queryByText(ownerUuid)).not.toBeInTheDocument();
    expect(screen.getByText('OWNER')).toBeInTheDocument();
    expect(screen.getByText('1 member')).toBeInTheDocument();
  });

  it('creates a group through the API, refreshes the list, and shows success feedback', async () => {
    const created = details({ groupId: 'g3', name: 'New Crew' });
    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        return Promise.resolve(
          resolvedWith([summary(), summary({ groupId: 'g3', name: 'New Crew' })]),
        );
      }
      return Promise.reject(new Error('Profile unavailable'));
    });
    mockedPost.mockResolvedValueOnce(resolvedWith(created));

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
    expect(await screen.findByText('Member user-2')).toBeInTheDocument();
  });

  it('blocks submit with an inline message when the group name is blank', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith([summary()]));

    render(<GroupsPage memberUserId="user-1" />);

    await screen.findByText('Hiking Club');

    fireEvent.click(screen.getByRole('button', { name: 'New group' }));
    fireEvent.click(screen.getByRole('button', { name: 'Create group' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Group name is required.');
    expect(mockedPost).not.toHaveBeenCalledWith('/groups', expect.anything());
  });

  it('updates an existing group via PUT without creating a duplicate group', async () => {
    const initialSummary = summary({
      groupId: 'g-friends',
      name: 'CircleUp Friends',
      description: 'Old description',
    });
    const initialDetails = details({
      groupId: 'g-friends',
      name: 'CircleUp Friends',
      description: 'Old description',
    });
    const updatedDetails = details({
      groupId: 'g-friends',
      name: 'CircleUp Friends Updated',
      description: 'Updated description',
    });
    const updatedSummary = summary({
      groupId: 'g-friends',
      name: 'CircleUp Friends Updated',
      description: 'Updated description',
    });

    mockedPost.mockImplementation((url) => {
      if (url === '/users/batch') {
        return Promise.resolve(resolvedWith([]));
      }
      return Promise.reject(new Error(`Unexpected POST ${url}`));
    });

    let listCallCount = 0;
    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        listCallCount += 1;
        return Promise.resolve(resolvedWith([listCallCount === 1 ? initialSummary : updatedSummary]));
      }
      if (url === '/groups/g-friends') {
        return Promise.resolve(resolvedWith(initialDetails));
      }
      return Promise.reject(new Error('Profile unavailable'));
    });
    mockedPut.mockResolvedValueOnce(resolvedWith(updatedDetails));

    render(<GroupsPage memberUserId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: /CircleUp Friends/ }));
    expect(await screen.findByRole('button', { name: 'Edit group' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Edit group' }));
    fireEvent.change(screen.getByLabelText('Group name'), {
      target: { value: 'CircleUp Friends Updated' },
    });
    fireEvent.change(screen.getByLabelText('Description'), {
      target: { value: 'Updated description' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() => {
      expect(mockedPut).toHaveBeenCalledWith('/groups/g-friends', {
        name: 'CircleUp Friends Updated',
        description: 'Updated description',
      });
    });
    expect(mockedPost).not.toHaveBeenCalledWith('/groups', expect.anything());

    expect(await screen.findByText('Group "CircleUp Friends Updated" was updated.')).toBeInTheDocument();
    expect(screen.getByText('Updated description')).toBeInTheDocument();
    expect(screen.getByText('OWNER')).toBeInTheDocument();
    expect(screen.getByText('2 members')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Back to my groups' }));
    expect(await screen.findByText('1 groups')).toBeInTheDocument();
    expect(screen.getByText('CircleUp Friends Updated')).toBeInTheDocument();
  });

  it('blocks edit submit on blank name and surfaces PUT API errors', async () => {
    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        return Promise.resolve(resolvedWith([summary({ groupId: 'g1', name: 'Hiking Club' })]));
      }
      if (url === '/groups/g1') {
        return Promise.resolve(resolvedWith(details({ groupId: 'g1', name: 'Hiking Club' })));
      }
      return Promise.reject(new Error('Profile unavailable'));
    });
    mockedPut.mockRejectedValueOnce(new Error('Only owners can edit this group.'));

    render(<GroupsPage memberUserId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: /Hiking Club/ }));
    fireEvent.click(await screen.findByRole('button', { name: 'Edit group' }));

    fireEvent.change(screen.getByLabelText('Group name'), { target: { value: '   ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Group name is required.');
    expect(mockedPut).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText('Group name'), { target: { value: 'Hiking Club 2' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(await screen.findByText('Only owners can edit this group.')).toBeInTheDocument();
  });

  it('supports owner archive, invite member, role update, remove member, and leave flows', async () => {
    const inviteeUuid = '11111111-2222-3333-4444-555555555555';
    const baseDetails = details({
      groupId: 'g1',
      name: 'Crew',
      status: 'ACTIVE',
      members: [
        { userId: 'user-1', role: 'OWNER', memberSince: '2026-12-18T04:00:00Z' },
        { userId: 'user-2', role: 'MEMBER', memberSince: '2026-12-18T05:00:00Z' },
      ],
    });
    mockedGet.mockImplementation((url) => {
      if (url === '/groups') {
        return Promise.resolve(resolvedWith([summary({ groupId: 'g1', name: 'Crew' })]));
      }
      if (url === '/groups/g1') {
        return Promise.resolve(resolvedWith(baseDetails));
      }
      if (url === '/users/search') {
        return Promise.resolve(
          resolvedWith([
            {
              userId: inviteeUuid,
              fullName: 'Bob Invitee',
              email: 'bob@example.com',
              profileImage: null,
            },
          ]),
        );
      }
      return Promise.reject(new Error('Profile unavailable'));
    });
    mockedPost.mockImplementation((url) => {
      if (url === '/groups/g1/invitations') {
        return Promise.resolve(
          resolvedWith({
            invitationId: 'inv-9',
            groupId: 'g1',
            inviteeUserId: inviteeUuid,
            invitedByUserId: 'user-1',
            status: 'PENDING',
            createdAt: '2026-12-18T06:00:00Z',
          }),
        );
      }
      if (url === '/groups/g1/archive') {
        return Promise.resolve(resolvedWith({ ...baseDetails, status: 'ARCHIVED' }));
      }
      return Promise.reject(new Error(`Unexpected POST ${url}`));
    });
    mockedPatch.mockResolvedValueOnce(
      resolvedWith({ userId: 'user-2', role: 'OWNER', memberSince: '2026-12-18T05:00:00Z' }),
    );
    mockedDelete.mockResolvedValueOnce(resolvedWith(undefined));

    render(<GroupsPage memberUserId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: /Crew/ }));
    expect(await screen.findByRole('button', { name: 'Archive group' })).toBeInTheDocument();

    // Search for invitee by name/email, select user, and send invitation
    fireEvent.change(screen.getByLabelText('Search by name or email'), {
      target: { value: 'bob' },
    });
    const selectBtn = await screen.findByRole('button', { name: 'Select' });
    expect(screen.getByText('Bob Invitee')).toBeInTheDocument();
    expect(screen.getByText('bob@example.com')).toBeInTheDocument();
    fireEvent.click(selectBtn);

    fireEvent.click(screen.getByRole('button', { name: 'Send invitation' }));
    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith('/groups/g1/invitations', {
        inviteeUserId: inviteeUuid,
      });
    });
    expect(await screen.findByText('Invitation sent.')).toBeInTheDocument();

    // Promote member
    fireEvent.click(screen.getByRole('button', { name: /Change role for Member user-2 to OWNER/ }));
    await waitFor(() => {
      expect(mockedPatch).toHaveBeenCalledWith('/groups/g1/members/user-2/role', { role: 'OWNER' });
    });

    // Remove member
    fireEvent.click(screen.getByRole('button', { name: /Remove Member user-2 from group/ }));
    await waitFor(() => {
      expect(mockedDelete).toHaveBeenCalledWith('/groups/g1/members/user-2');
    });

    // Archive group with confirmation
    fireEvent.click(screen.getByRole('button', { name: 'Archive group' }));
    fireEvent.click(screen.getByRole('button', { name: 'Confirm archive' }));
    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith('/groups/g1/archive');
    });
    expect(await screen.findByText(/This group is archived/)).toBeInTheDocument();
  });

  it('supports contextual Report Group and Report User actions without manual UUID input', async () => {
    const groupUuid = 'aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa';
    const ownerUuid = '11111111-1111-1111-1111-111111111111';
    const otherUuid = '22222222-2222-2222-2222-222222222222';

    mockedGet
      .mockResolvedValueOnce(resolvedWith([summary({ groupId: groupUuid, name: 'Road Trip', createdByUserId: ownerUuid })]))
      .mockResolvedValueOnce(
        resolvedWith(
          details({
            groupId: groupUuid,
            name: 'Road Trip',
            createdByUserId: ownerUuid,
            members: [
              { userId: ownerUuid, role: 'OWNER', memberSince: '2026-12-18T04:00:00Z' },
              { userId: otherUuid, role: 'MEMBER', memberSince: '2026-12-18T05:00:00Z' },
            ],
          }),
        ),
      );
    mockedPost.mockImplementation((url) => {
      if (url === '/users/batch') {
        return Promise.resolve(
          resolvedWith([
            { userId: ownerUuid, fullName: 'Current Owner', email: 'owner@test.com', profileImage: null },
            { userId: otherUuid, fullName: 'Asha Member', email: 'asha@test.com', profileImage: null },
          ]),
        );
      }
      if (url === '/reports') {
        return Promise.resolve(
          resolvedWith({
            id: '99999999-9999-9999-9999-999999999999',
            reporterUserId: ownerUuid,
            targetType: 'GROUP',
            targetId: groupUuid,
            reason: 'SPAM',
            description: 'Spammy links',
            status: 'PENDING',
            resolutionNote: null,
            resolvedAt: null,
            createdAt: '2026-12-24T05:00:00Z',
            updatedAt: '2026-12-24T05:00:00Z',
          }),
        );
      }
      return Promise.reject(new Error(`Unexpected POST ${url}`));
    });

    render(<GroupsPage memberUserId={ownerUuid} />);

    fireEvent.click(await screen.findByRole('button', { name: /Road Trip/ }));
    expect(await screen.findByText('Asha Member')).toBeInTheDocument();

    // Report User is only rendered for other members, never for the current user
    expect(screen.queryByRole('button', { name: 'Report Current Owner' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Report Asha Member' })).toBeInTheDocument();

    // Open three-dot menu and trigger Report Group
    fireEvent.click(screen.getByRole('button', { name: 'More group actions' }));
    fireEvent.click(await screen.findByRole('menuitem', { name: 'Report Group' }));

    expect(await screen.findByRole('heading', { name: 'Report Group' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Target ID')).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('Details (optional)'), {
      target: { value: 'Spammy links' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Submit Report' }));

    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith('/reports', {
        targetType: 'GROUP',
        targetId: groupUuid,
        reason: 'SPAM',
        description: 'Spammy links',
      });
    });
    expect(await screen.findByText('Report submitted')).toBeInTheDocument();
  });
});
