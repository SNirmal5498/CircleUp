import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiClientError } from '../../../shared/api/apiError';
import { mediaApi } from '../api/mediaApi';
import { MediaAlbumsPage } from '../pages/MediaAlbumsPage';
import type { AlbumResponse } from '../types/media';

const GROUP_ID = '11111111-1111-1111-1111-111111111111';

const sampleAlbum: AlbumResponse = {
  id: '22222222-2222-2222-2222-222222222222',
  groupId: GROUP_ID,
  createdBy: '33333333-3333-3333-3333-333333333333',
  title: 'College Trip',
  description: 'Trip photos',
  visibility: 'GROUP_MEMBERS',
  createdAt: '2026-12-19T10:00:00Z',
  updatedAt: '2026-12-19T10:00:00Z',
};

import { AuthContext } from '../../../app/providers/authContext';
import { groupsApi } from '../../groups/api/groupsApi';
import type { GroupSummary } from '../../groups/types';

const sampleGroup: GroupSummary = {
  groupId: GROUP_ID,
  name: 'Goa Trip Squad',
  description: 'Trip planning',
  createdByUserId: '33333333-3333-3333-3333-333333333333',
  createdAt: '2026-12-19T10:00:00Z',
  status: 'ACTIVE',
  archivedAt: null,
  updatedAt: '2026-12-19T10:00:00Z',
};

describe('MediaAlbumsPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('selects group by name, omits manual UUID input, loads albums, empty state, and navigation', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockResolvedValue([sampleGroup]);
    const listSpy = vi
      .spyOn(mediaApi, 'listGroupAlbums')
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([sampleAlbum]);

    const mockAuth = {
      status: 'authenticated' as const,
      isAuthenticated: true,
      user: { id: '33333333-3333-3333-3333-333333333333', email: 'a@example.com', roles: ['ROLE_USER'] },
      accessToken: 'tok',
      hasRole: () => false,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      setSession: vi.fn(),
      clearSession: vi.fn(),
    };

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter initialEntries={['/media']}>
          <Routes>
            <Route path="/media" element={<MediaAlbumsPage />} />
            <Route path="/media/albums/:albumId" element={<div>Album Detail Target</div>} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    expect(screen.queryByLabelText('Group ID (UUID)')).not.toBeInTheDocument();
    expect(screen.queryByText(/Advanced: Enter Group ID manually/i)).not.toBeInTheDocument();

    const select = await screen.findByLabelText('Select Group');
    await waitFor(() => {
      expect(screen.getByRole('option', { name: 'Goa Trip Squad' })).toBeInTheDocument();
    });

    fireEvent.change(select, { target: { value: GROUP_ID } });
    await waitFor(() => {
      expect(screen.getByText('No albums yet')).toBeInTheDocument();
    });
    expect(listSpy).toHaveBeenCalledWith(GROUP_ID);

    fireEvent.click(screen.getAllByRole('button', { name: 'New Album' })[0]);
    expect(screen.getByLabelText('Title (required)')).toBeInTheDocument();
  });

  it('navigates from an album card to album detail', async () => {
    vi.spyOn(mediaApi, 'listGroupAlbums').mockResolvedValueOnce([sampleAlbum]);

    render(
      <MemoryRouter initialEntries={[`/media?groupId=${GROUP_ID}`]}>
        <Routes>
          <Route path="/media" element={<MediaAlbumsPage />} />
          <Route path="/media/albums/:albumId" element={<div>Album Detail Target</div>} />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Open Album' }));
    expect(screen.getByText('Album Detail Target')).toBeInTheDocument();
  });

  it('handles 503 error with retry and creates a new album', async () => {
    vi.spyOn(mediaApi, 'listGroupAlbums')
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 503,
          code: 'GROUP_MEMBERSHIP_UNAVAILABLE',
          message: 'Group membership unavailable',
        }),
      )
      .mockResolvedValueOnce([]);
    const createSpy = vi.spyOn(mediaApi, 'createAlbum').mockResolvedValue(sampleAlbum);

    render(
      <MemoryRouter initialEntries={[`/media?groupId=${GROUP_ID}`]}>
        <Routes>
          <Route path="/media" element={<MediaAlbumsPage />} />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByText('Group membership unavailable')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Retry' }));
    await waitFor(() => {
      expect(screen.getByText('No albums yet')).toBeInTheDocument();
    });

    fireEvent.click(screen.getAllByRole('button', { name: 'New Album' })[0]);
    fireEvent.change(screen.getByLabelText('Title (required)'), {
      target: { value: 'College Trip' },
    });
    fireEvent.change(screen.getByLabelText('Description (optional)'), {
      target: { value: 'Trip photos' },
    });
    fireEvent.change(screen.getByLabelText('Visibility'), {
      target: { value: 'PRIVATE' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Create Album' }));

    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });
    expect(createSpy).toHaveBeenCalledWith({
      groupId: GROUP_ID,
      title: 'College Trip',
      description: 'Trip photos',
      visibility: 'PRIVATE',
    });
  });

  it('deletes an album on confirmation and displays 409 conflict when non-empty', async () => {
    vi.spyOn(mediaApi, 'listGroupAlbums').mockResolvedValue([sampleAlbum]);
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const deleteSpy = vi
      .spyOn(mediaApi, 'deleteAlbum')
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 409,
          code: 'CONFLICT',
          message: 'Album cannot be deleted while it still contains media items.',
        }),
      )
      .mockResolvedValueOnce(undefined);

    render(
      <MemoryRouter initialEntries={[`/media?groupId=${GROUP_ID}`]}>
        <Routes>
          <Route path="/media" element={<MediaAlbumsPage />} />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    await waitFor(() => {
      expect(
        screen.getByText('Album cannot be deleted while it still contains media items.'),
      ).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    await waitFor(() => {
      expect(screen.queryByText('College Trip')).not.toBeInTheDocument();
    });
    expect(deleteSpy).toHaveBeenCalledTimes(2);
  });

  it('loads user groups into dropdown, auto-loads albums on select, and removes Agent 2 notice', async () => {
    const groupsSpy = vi
      .spyOn(groupsApi, 'listGroupsForMember')
      .mockResolvedValue([sampleGroup]);
    const listSpy = vi
      .spyOn(mediaApi, 'listGroupAlbums')
      .mockResolvedValue([sampleAlbum]);

    const mockAuth = {
      status: 'authenticated' as const,
      isAuthenticated: true,
      user: { id: '33333333-3333-3333-3333-333333333333', email: 'a@example.com', roles: ['ROLE_USER'] },
      accessToken: 'tok',
      hasRole: () => false,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      setSession: vi.fn(),
      clearSession: vi.fn(),
    };

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter initialEntries={['/media']}>
          <Routes>
            <Route path="/media" element={<MediaAlbumsPage />} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    expect(screen.queryByText(/Agent 2/i)).not.toBeInTheDocument();

    const select = await screen.findByLabelText('Select Group');
    await waitFor(() => {
      expect(screen.getByRole('option', { name: 'Goa Trip Squad' })).toBeInTheDocument();
    });
    expect(groupsSpy).toHaveBeenCalledWith('33333333-3333-3333-3333-333333333333');

    fireEvent.change(select, { target: { value: GROUP_ID } });
    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });
    expect(listSpy).toHaveBeenCalledWith(GROUP_ID);
  });

  it('switches to All Group Media tab and loads group media with view/download actions', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockResolvedValue([sampleGroup]);
    vi.spyOn(mediaApi, 'listGroupAlbums').mockResolvedValue([sampleAlbum]);
    const listGroupMediaSpy = vi.spyOn(mediaApi, 'listGroupMedia').mockResolvedValue({
      items: [
        {
          id: '44444444-4444-4444-4444-444444444444',
          albumId: sampleAlbum.id,
          groupId: GROUP_ID,
          uploadedBy: '33333333-3333-3333-3333-333333333333',
          mediaType: 'IMAGE',
          originalFilename: 'beach.png',
          contentType: 'image/png',
          fileSizeBytes: 2048,
          uploadStatus: 'READY',
          caption: 'Sunset',
          createdAt: '2026-12-20T10:00:00Z',
        },
      ],
      page: 0,
      size: 12,
      totalItems: 1,
      totalPages: 1,
    });
    const dlSpy = vi.spyOn(mediaApi, 'getDownloadUrl').mockResolvedValue({
      mediaId: '44444444-4444-4444-4444-444444444444',
      downloadUrl: 'http://localhost:9000/circleup-media/beach.png?sig=1',
      expiresAt: '2026-12-20T10:15:00Z',
    });

    render(
      <MemoryRouter initialEntries={[`/media?groupId=${GROUP_ID}`]}>
        <Routes>
          <Route path="/media" element={<MediaAlbumsPage />} />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('tab', { name: 'All Group Media' }));
    await waitFor(() => {
      expect(screen.getByText('beach.png')).toBeInTheDocument();
    });
    expect(listGroupMediaSpy).toHaveBeenCalledWith(GROUP_ID, { page: 0, size: 12 });

    fireEvent.click(screen.getByRole('button', { name: 'View' }));
    await waitFor(() => {
      expect(screen.getByRole('img', { name: 'beach.png' })).toBeInTheDocument();
    });
    expect(dlSpy).toHaveBeenCalledWith('44444444-4444-4444-4444-444444444444');
  });

  it('omits manual Group ID input and shows empty state when user has no groups', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockResolvedValue([]);
    const mockAuth = {
      status: 'authenticated' as const,
      isAuthenticated: true,
      user: { id: '33333333-3333-3333-3333-333333333333', email: 'a@example.com', roles: ['ROLE_USER'] },
      accessToken: 'tok',
      hasRole: () => false,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      setSession: vi.fn(),
      clearSession: vi.fn(),
    };

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter initialEntries={['/media']}>
          <Routes>
            <Route path="/media" element={<MediaAlbumsPage />} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    const select = await screen.findByLabelText('Select Group');
    await waitFor(() => {
      expect(select).toBeDisabled();
      expect(screen.getByRole('option', { name: /No groups available/i })).toBeInTheDocument();
    });
    expect(screen.queryByLabelText('Group ID (UUID)')).not.toBeInTheDocument();
    expect(screen.queryByText(/Advanced: Enter Group ID manually/i)).not.toBeInTheDocument();
  });

  it('surfaces a warning notice when loading user groups fails', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockRejectedValue(new Error('Groups service unreachable'));
    const mockAuth = {
      status: 'authenticated' as const,
      isAuthenticated: true,
      user: { id: '33333333-3333-3333-3333-333333333333', email: 'a@example.com', roles: ['ROLE_USER'] },
      accessToken: 'tok',
      hasRole: () => false,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      setSession: vi.fn(),
      clearSession: vi.fn(),
    };

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter initialEntries={['/media']}>
          <Routes>
            <Route path="/media" element={<MediaAlbumsPage />} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    expect(await screen.findByText('Groups service unreachable')).toBeInTheDocument();
  });
});
