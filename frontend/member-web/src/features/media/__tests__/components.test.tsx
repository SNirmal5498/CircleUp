import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { AlbumCard } from '../components/AlbumCard';
import { MediaGrid } from '../components/MediaGrid';
import { UploadDropzone } from '../components/UploadDropzone';
import type { AlbumResponse, MediaItemResponse } from '../types/media';

describe('media components', () => {
  it('renders AlbumCard with visibility badge and action handlers', () => {
    const album: AlbumResponse = {
      id: 'album-1',
      groupId: 'group-1',
      createdBy: 'user-1',
      title: 'College Trip',
      description: 'Best weekend photos',
      visibility: 'PRIVATE',
      createdAt: '2026-12-19T10:00:00Z',
      updatedAt: '2026-12-19T10:00:00Z',
    };
    const onSelect = vi.fn();
    const onDelete = vi.fn();

    render(<AlbumCard album={album} onSelect={onSelect} onDelete={onDelete} />);

    expect(screen.getByText('College Trip')).toBeInTheDocument();
    expect(screen.getByText('Best weekend photos')).toBeInTheDocument();
    expect(screen.getByText('Private')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Open Album' }));
    expect(onSelect).toHaveBeenCalledWith(album);

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }));
    expect(onDelete).toHaveBeenCalledWith(album);
  });

  it('renders MediaGrid empty state and disables view/download for PENDING items', () => {
    const { rerender } = render(<MediaGrid items={[]} />);
    expect(screen.getByText('No media items yet')).toBeInTheDocument();

    const readyItem: MediaItemResponse = {
      id: 'm1',
      albumId: null,
      groupId: 'g1',
      uploadedBy: 'u1',
      mediaType: 'IMAGE',
      originalFilename: 'sunset.jpg',
      contentType: 'image/jpeg',
      fileSizeBytes: 2048,
      uploadStatus: 'READY',
      caption: 'Evening sky',
      createdAt: '2026-12-19T10:00:00Z',
    };
    const pendingItem: MediaItemResponse = {
      ...readyItem,
      id: 'm2',
      originalFilename: 'uploading.png',
      uploadStatus: 'PENDING',
    };

    const onView = vi.fn();
    const onDownload = vi.fn();
    rerender(
      <MediaGrid items={[readyItem, pendingItem]} onView={onView} onDownload={onDownload} />,
    );

    const viewButtons = screen.getAllByRole('button', { name: 'View' });
    expect(viewButtons[0]).toBeEnabled();
    expect(viewButtons[1]).toBeDisabled();

    fireEvent.click(viewButtons[0]);
    expect(onView).toHaveBeenCalledWith(readyItem);
  });

  it('validates files in UploadDropzone and submits valid JPEG files', async () => {
    const onUpload = vi.fn().mockResolvedValue(undefined);
    render(<UploadDropzone onUpload={onUpload} />);

    const input = screen.getByLabelText('Choose image file');

    const badFile = new File(['vid'], 'video.mp4', { type: 'video/mp4' });
    fireEvent.change(input, { target: { files: [badFile] } });
    expect(screen.getByRole('alert')).toHaveTextContent(/video uploads are not currently enabled/i);

    const goodFile = new File(['img'], 'photo.jpg', { type: 'image/jpeg' });
    fireEvent.change(input, { target: { files: [goodFile] } });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.getByText('photo.jpg')).toBeInTheDocument();

    fireEvent.change(screen.getByPlaceholderText('Add an optional caption'), {
      target: { value: 'At the beach' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Upload Image' }));

    await waitFor(() => {
      expect(onUpload).toHaveBeenCalledWith(goodFile, 'At the beach');
      expect(screen.queryByText('photo.jpg')).not.toBeInTheDocument();
    });
  });
});
