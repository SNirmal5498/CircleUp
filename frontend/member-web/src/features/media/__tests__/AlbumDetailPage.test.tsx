import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiClientError } from '../../../shared/api/apiError';
import * as mediaApiModule from '../api/mediaApi';
import { AlbumDetailPage } from '../pages/AlbumDetailPage';
import type { AlbumResponse, MediaItemResponse } from '../types/media';

const GROUP_ID = '11111111-1111-1111-1111-111111111111';
const ALBUM_ID = '22222222-2222-2222-2222-222222222222';

const sampleAlbum: AlbumResponse = {
  id: ALBUM_ID,
  groupId: GROUP_ID,
  createdBy: '33333333-3333-3333-3333-333333333333',
  title: 'College Trip',
  description: 'Trip photos',
  visibility: 'GROUP_MEMBERS',
  createdAt: '2026-12-19T10:00:00Z',
  updatedAt: '2026-12-19T10:00:00Z',
};

const sampleMedia: MediaItemResponse = {
  id: '44444444-4444-4444-4444-444444444444',
  albumId: ALBUM_ID,
  groupId: GROUP_ID,
  uploadedBy: '33333333-3333-3333-3333-333333333333',
  mediaType: 'IMAGE',
  originalFilename: 'sunset.jpg',
  contentType: 'image/jpeg',
  fileSizeBytes: 2048,
  uploadStatus: 'READY',
  caption: 'Beach sunset',
  createdAt: '2026-12-19T10:05:00Z',
};

function renderPage() {
  return render(
    <MemoryRouter initialEntries={[`/media/albums/${ALBUM_ID}`]}>
      <Routes>
        <Route path="/media/albums/:albumId" element={<AlbumDetailPage />} />
        <Route path="/media" element={<div>Albums List</div>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('AlbumDetailPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('loads album details, paginated media items, view, download, and delete flows', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockResolvedValue(sampleAlbum);
    const listMediaSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'listAlbumMedia')
      .mockResolvedValueOnce({
        content: [sampleMedia],
        page: 0,
        size: 12,
        totalElements: 2,
        totalPages: 2,
      })
      .mockResolvedValueOnce({
        content: [{ ...sampleMedia, id: 'm-2', originalFilename: 'page2.jpg' }],
        page: 1,
        size: 12,
        totalElements: 2,
        totalPages: 2,
      })
      .mockResolvedValueOnce({
        content: [],
        page: 1,
        size: 12,
        totalElements: 0,
        totalPages: 0,
      });

    vi.spyOn(mediaApiModule.mediaApi, 'getDownloadUrl').mockResolvedValue({
      mediaId: sampleMedia.id,
      downloadUrl: 'http://localhost:9000/circleup-media/sunset.jpg?sig=1',
      expiresAt: '2026-12-19T10:20:00Z',
    });
    const openSpy = vi.spyOn(window, 'open').mockImplementation(() => null);
    const downloadFileSpy = vi
      .spyOn(mediaApiModule, 'downloadFileFromPresignedUrl')
      .mockResolvedValue(undefined);
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const deleteSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'deleteMediaItem')
      .mockResolvedValue(undefined);

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
      expect(screen.getByText('sunset.jpg')).toBeInTheDocument();
    });
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'View' }));
    await waitFor(() => {
      expect(screen.getByRole('img', { name: 'sunset.jpg' })).toHaveAttribute(
        'src',
        'http://localhost:9000/circleup-media/sunset.jpg?sig=1',
      );
    });

    fireEvent.click(screen.getByRole('button', { name: 'Download' }));
    await waitFor(() => {
      expect(downloadFileSpy).toHaveBeenCalledWith(
        'http://localhost:9000/circleup-media/sunset.jpg?sig=1',
        'sunset.jpg',
      );
    });
    expect(openSpy).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Next' }));
    await waitFor(() => {
      expect(screen.getByText('page2.jpg')).toBeInTheDocument();
    });
    expect(listMediaSpy).toHaveBeenCalledWith(ALBUM_ID, { page: 1, size: 12 });

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    await waitFor(() => {
      expect(deleteSpy).toHaveBeenCalledWith('m-2');
      expect(screen.getByText('No media items yet')).toBeInTheDocument();
    });
  });

  it('executes 3-stage upload flow and refreshes gallery on success', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockResolvedValue(sampleAlbum);
    const listMediaSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'listAlbumMedia')
      .mockResolvedValueOnce({
        content: [],
        page: 0,
        size: 12,
        totalElements: 0,
        totalPages: 0,
      })
      .mockResolvedValueOnce({
        content: [sampleMedia],
        page: 0,
        size: 12,
        totalElements: 1,
        totalPages: 1,
      });

    const createUrlSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'createUploadUrl')
      .mockResolvedValue({
        mediaId: sampleMedia.id,
        uploadUrl: 'http://localhost:9000/circleup-media/put?sig=1',
        requiredHeaders: { 'Content-Type': 'image/jpeg' },
        expiresAt: '2026-12-19T10:15:00Z',
        uploadStatus: 'PENDING',
      });
    const presignedPutSpy = vi
      .spyOn(mediaApiModule, 'uploadFileToPresignedUrl')
      .mockResolvedValue(undefined);
    const completeSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'completeUpload')
      .mockResolvedValue(sampleMedia);

    renderPage();

    await waitFor(() => {
      expect(screen.getByText('No media items yet')).toBeInTheDocument();
    });

    const file = new File(['img'], 'sunset.jpg', { type: 'image/jpeg' });
    fireEvent.change(screen.getByLabelText('Choose image file'), {
      target: { files: [file] },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Upload Image' }));

    await waitFor(() => {
      expect(screen.getByText('sunset.jpg')).toBeInTheDocument();
    });

    expect(createUrlSpy).toHaveBeenCalledTimes(1);
    expect(presignedPutSpy).toHaveBeenCalledTimes(1);
    expect(completeSpy).toHaveBeenCalledWith({ mediaId: sampleMedia.id });
    expect(listMediaSpy).toHaveBeenCalledTimes(2);
  });

  it('reports failures at each upload stage without corrupting state', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockResolvedValue(sampleAlbum);
    vi.spyOn(mediaApiModule.mediaApi, 'listAlbumMedia').mockResolvedValue({
      content: [],
      page: 0,
      size: 12,
      totalElements: 0,
      totalPages: 0,
    });

    const createUrlSpy = vi.spyOn(mediaApiModule.mediaApi, 'createUploadUrl');
    const presignedPutSpy = vi.spyOn(mediaApiModule, 'uploadFileToPresignedUrl');
    const cancelSpy = vi.spyOn(mediaApiModule.mediaApi, 'cancelUpload').mockResolvedValue(undefined);
    const completeSpy = vi.spyOn(mediaApiModule.mediaApi, 'completeUpload');

    renderPage();
    await waitFor(() => {
      expect(screen.getByText('No media items yet')).toBeInTheDocument();
    });

    const file = new File(['img'], 'sunset.jpg', { type: 'image/jpeg' });

    // Stage 1 failure
    createUrlSpy.mockRejectedValueOnce(
      new ApiClientError({ status: 403, message: 'Private album upload denied' }),
    );
    fireEvent.change(screen.getByLabelText('Choose image file'), {
      target: { files: [file] },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Upload Image' }));
    await waitFor(() => {
      expect(screen.getByText('Private album upload denied')).toBeInTheDocument();
    });

    // Stage 2 failure (MinIO PUT) — cancels PENDING upload and preserves original error even if cancel fails
    createUrlSpy.mockResolvedValueOnce({
      mediaId: sampleMedia.id,
      uploadUrl: 'http://localhost:9000/circleup-media/put?sig=1',
      requiredHeaders: { 'Content-Type': 'image/jpeg' },
      expiresAt: '2026-12-19T10:15:00Z',
      uploadStatus: 'PENDING',
    });
    presignedPutSpy.mockRejectedValueOnce(new Error('Presigned upload failed with HTTP 403.'));
    cancelSpy.mockRejectedValueOnce(new Error('Cancel request failed'));
    fireEvent.change(screen.getByLabelText('Choose image file'), {
      target: { files: [file] },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Upload Image' }));
    await waitFor(() => {
      expect(screen.getByText('Presigned upload failed with HTTP 403.')).toBeInTheDocument();
    });
    expect(cancelSpy).toHaveBeenCalledWith(sampleMedia.id);

    // Stage 3 failure (completeUpload)
    createUrlSpy.mockResolvedValueOnce({
      mediaId: sampleMedia.id,
      uploadUrl: 'http://localhost:9000/circleup-media/put?sig=1',
      requiredHeaders: { 'Content-Type': 'image/jpeg' },
      expiresAt: '2026-12-19T10:15:00Z',
      uploadStatus: 'PENDING',
    });
    presignedPutSpy.mockResolvedValueOnce(undefined);
    completeSpy.mockRejectedValueOnce(
      new ApiClientError({ status: 409, message: 'Uploaded object missing in storage' }),
    );
    fireEvent.change(screen.getByLabelText('Choose image file'), {
      target: { files: [file] },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Upload Image' }));
    await waitFor(() => {
      expect(screen.getByText('Uploaded object missing in storage')).toBeInTheDocument();
    });
  });

  it('displays 403/404/503 error state when loading album fails', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockRejectedValue(
      new ApiClientError({ status: 404, message: 'Album not found' }),
    );
    vi.spyOn(mediaApiModule.mediaApi, 'listAlbumMedia').mockResolvedValue({
      content: [],
      page: 0,
      size: 12,
      totalElements: 0,
      totalPages: 0,
    });

    renderPage();
    await waitFor(() => {
      expect(screen.getByText('Album not found')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
    });
  });

  it('shows an error notice when downloading a media item fails', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockResolvedValue(sampleAlbum);
    vi.spyOn(mediaApiModule.mediaApi, 'listAlbumMedia').mockResolvedValue({
      content: [sampleMedia],
      page: 0,
      size: 12,
      totalElements: 1,
      totalPages: 1,
    });
    vi.spyOn(mediaApiModule.mediaApi, 'getDownloadUrl').mockResolvedValue({
      mediaId: sampleMedia.id,
      downloadUrl: 'http://localhost:9000/circleup-media/sunset.jpg?sig=1',
      expiresAt: '2026-12-19T10:20:00Z',
    });
    vi.spyOn(mediaApiModule, 'downloadFileFromPresignedUrl').mockRejectedValue(
      new Error('Presigned download failed with HTTP 403.'),
    );

    renderPage();
    await waitFor(() => {
      expect(screen.getByText('sunset.jpg')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Download' }));
    await waitFor(() => {
      expect(screen.getByText('Presigned download failed with HTTP 403.')).toBeInTheDocument();
    });
  });

  it('edits album title, clears description to null, and surfaces update errors', async () => {
    vi.spyOn(mediaApiModule.mediaApi, 'getAlbumById').mockResolvedValue(sampleAlbum);
    vi.spyOn(mediaApiModule.mediaApi, 'listAlbumMedia').mockResolvedValue({
      content: [],
      page: 0,
      size: 12,
      totalElements: 0,
      totalPages: 0,
    });
    const updateSpy = vi
      .spyOn(mediaApiModule.mediaApi, 'updateAlbum')
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 403,
          code: 'FORBIDDEN',
          message: 'Only the album creator can edit this album.',
        }),
      )
      .mockResolvedValueOnce({
        ...sampleAlbum,
        title: 'Renamed Trip',
        description: null,
        visibility: 'PRIVATE',
      });

    renderPage();
    await waitFor(() => {
      expect(screen.getByText('College Trip')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Edit Album' }));
    fireEvent.change(screen.getByLabelText('Album Title'), { target: { value: 'Renamed Trip' } });
    fireEvent.change(screen.getByLabelText('Album Description'), { target: { value: '' } });
    fireEvent.change(screen.getByLabelText('Album Visibility'), { target: { value: 'PRIVATE' } });

    fireEvent.click(screen.getByRole('button', { name: 'Save Changes' }));
    expect(await screen.findByText('Only the album creator can edit this album.')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Save Changes' }));
    await waitFor(() => {
      expect(screen.getByText('Renamed Trip')).toBeInTheDocument();
      expect(screen.getByText('Album details updated.')).toBeInTheDocument();
    });
    expect(updateSpy).toHaveBeenCalledWith(sampleAlbum.id, {
      title: 'Renamed Trip',
      description: null,
      visibility: 'PRIVATE',
    });
  });
});
