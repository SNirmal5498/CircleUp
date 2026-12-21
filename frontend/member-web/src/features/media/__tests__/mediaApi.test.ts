import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { httpClient } from '../../../shared/api/httpClient';
import {
  downloadFileFromPresignedUrl,
  mediaApi,
  uploadFileToPresignedUrl,
} from '../api/mediaApi';
import type {
  AlbumResponse,
  DownloadUrlResponse,
  MediaItemResponse,
  MediaPageResponse,
  MediaPagedResponse,
  UploadUrlResponse,
} from '../types/media';

describe('mediaApi', () => {
  const originalFetch = globalThis.fetch;

  beforeEach(() => {
    vi.restoreAllMocks();
  });

  afterEach(() => {
    globalThis.fetch = originalFetch;
  });

  it('calls album endpoints via authenticated httpClient', async () => {
    const album: AlbumResponse = {
      id: 'album-1',
      groupId: 'group-1',
      createdBy: 'user-1',
      title: 'Trip',
      description: 'Weekend photos',
      visibility: 'GROUP_MEMBERS',
      createdAt: '2026-12-19T10:00:00Z',
      updatedAt: '2026-12-19T10:00:00Z',
    };

    const getSpy = vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [album] });
    const postSpy = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: album });
    const patchSpy = vi.spyOn(httpClient, 'patch').mockResolvedValue({ data: album });
    const deleteSpy = vi.spyOn(httpClient, 'delete').mockResolvedValue({ data: undefined });

    await expect(mediaApi.listGroupAlbums('group-1')).resolves.toEqual([album]);
    expect(getSpy).toHaveBeenCalledWith('/media/groups/group-1/albums');

    await expect(
      mediaApi.createAlbum({ groupId: 'group-1', title: 'Trip' }),
    ).resolves.toEqual(album);
    expect(postSpy).toHaveBeenCalledWith('/media/albums', {
      groupId: 'group-1',
      title: 'Trip',
    });

    await expect(mediaApi.updateAlbum('album-1', { title: 'Updated' })).resolves.toEqual(album);
    expect(patchSpy).toHaveBeenCalledWith('/media/albums/album-1', { title: 'Updated' });

    await expect(mediaApi.deleteAlbum('album-1')).resolves.toBeUndefined();
    expect(deleteSpy).toHaveBeenCalledWith('/media/albums/album-1');
  });

  it('preserves PagedResponse vs PageResponse pagination envelopes', async () => {
    const item: MediaItemResponse = {
      id: 'media-1',
      albumId: 'album-1',
      groupId: 'group-1',
      uploadedBy: 'user-1',
      mediaType: 'IMAGE',
      originalFilename: 'photo.jpg',
      contentType: 'image/jpeg',
      fileSizeBytes: 1024,
      uploadStatus: 'READY',
      caption: null,
      createdAt: '2026-12-19T10:00:00Z',
    };

    const groupPage: MediaPagedResponse<MediaItemResponse> = {
      items: [item],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
    };
    const albumPage: MediaPageResponse<MediaItemResponse> = {
      content: [item],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
    };

    const getSpy = vi
      .spyOn(httpClient, 'get')
      .mockResolvedValueOnce({ data: groupPage })
      .mockResolvedValueOnce({ data: albumPage });

    const groupResult = await mediaApi.listGroupMedia('group-1', { page: 0, size: 20 });
    expect(groupResult.items).toHaveLength(1);
    expect(groupResult.totalItems).toBe(1);
    expect(getSpy).toHaveBeenNthCalledWith(1, '/media/groups/group-1/items', {
      params: { page: 0, size: 20 },
    });

    const albumResult = await mediaApi.listAlbumMedia('album-1', { page: 0, size: 20 });
    expect(albumResult.content).toHaveLength(1);
    expect(albumResult.totalElements).toBe(1);
    expect(getSpy).toHaveBeenNthCalledWith(2, '/media/albums/album-1/items', {
      params: { page: 0, size: 20 },
    });
  });

  it('uploads directly to presigned MinIO URL via native fetch without Authorization or cookies', async () => {
    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 200 }));
    globalThis.fetch = fetchMock;

    const file = new File(['abc'], 'photo.jpg', { type: 'image/jpeg' });
    await uploadFileToPresignedUrl(
      'http://localhost:9000/circleup-media/test-key?X-Amz-Signature=sig',
      file,
      {
        'Content-Type': 'image/jpeg',
        Authorization: 'Bearer should-be-stripped',
        Cookie: 'session=should-be-stripped',
      },
    );

    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [calledUrl, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(calledUrl).toContain('http://localhost:9000/circleup-media/test-key');
    expect(init.method).toBe('PUT');
    expect(init.credentials).toBe('omit');
    expect(init.body).toBe(file);
    expect(init.headers).toEqual({ 'Content-Type': 'image/jpeg' });
  });

  it('throws when presigned MinIO PUT fails', async () => {
    globalThis.fetch = vi.fn().mockResolvedValue(new Response(null, { status: 403 }));
    const file = new File(['abc'], 'photo.jpg', { type: 'image/jpeg' });

    await expect(
      uploadFileToPresignedUrl('http://localhost:9000/circleup-media/test-key', file, {
        'Content-Type': 'image/jpeg',
      }),
    ).rejects.toThrow(/HTTP 403/);
  });

  it('orchestrates 3-stage uploadMediaFile and fetches download URLs', async () => {
    const uploadInit: UploadUrlResponse = {
      mediaId: 'media-99',
      uploadUrl: 'http://localhost:9000/circleup-media/obj?sig=1',
      requiredHeaders: { 'Content-Type': 'image/png' },
      expiresAt: '2026-12-19T10:15:00Z',
      uploadStatus: 'PENDING',
    };
    const completedItem: MediaItemResponse = {
      id: 'media-99',
      albumId: 'album-1',
      groupId: 'group-1',
      uploadedBy: 'user-1',
      mediaType: 'IMAGE',
      originalFilename: 'snap.png',
      contentType: 'image/png',
      fileSizeBytes: 4,
      uploadStatus: 'READY',
      caption: 'Hello',
      createdAt: '2026-12-19T10:01:00Z',
    };
    const downloadResp: DownloadUrlResponse = {
      mediaId: 'media-99',
      downloadUrl: 'http://localhost:9000/circleup-media/obj?get-sig=1',
      expiresAt: '2026-12-19T10:16:00Z',
    };

    const postSpy = vi
      .spyOn(httpClient, 'post')
      .mockResolvedValueOnce({ data: uploadInit })
      .mockResolvedValueOnce({ data: completedItem });
    const getSpy = vi.spyOn(httpClient, 'get').mockResolvedValueOnce({ data: downloadResp });

    const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 200 }));
    globalThis.fetch = fetchMock;

    const file = new File(['data'], 'snap.png', { type: 'image/png' });
    const result = await mediaApi.uploadMediaFile({
      groupId: 'group-1',
      albumId: 'album-1',
      file,
      caption: '  Hello  ',
    });

    expect(result).toEqual(completedItem);
    expect(postSpy).toHaveBeenNthCalledWith(1, '/media/upload-url', {
      groupId: 'group-1',
      albumId: 'album-1',
      originalFilename: 'snap.png',
      contentType: 'image/png',
      fileSizeBytes: 4,
      mediaType: 'IMAGE',
      caption: 'Hello',
    });
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(postSpy).toHaveBeenNthCalledWith(2, '/media/complete', { mediaId: 'media-99' });

    await expect(mediaApi.getDownloadUrl('media-99')).resolves.toEqual(downloadResp);
    expect(getSpy).toHaveBeenCalledWith('/media/media-99/download-url');
  });

  it('rejects invalid files in uploadMediaFile before calling API', async () => {
    const postSpy = vi.spyOn(httpClient, 'post');
    const videoFile = new File(['vid'], 'clip.mp4', { type: 'video/mp4' });

    await expect(
      mediaApi.uploadMediaFile({ groupId: 'group-1', file: videoFile }),
    ).rejects.toThrow(/video uploads are not currently enabled/i);
    expect(postSpy).not.toHaveBeenCalled();
  });

  it('calls cancelUpload endpoint and cancels PENDING uploads on presigned PUT failure without masking the error', async () => {
    const postSpy = vi.spyOn(httpClient, 'post').mockResolvedValueOnce({ data: undefined });
    await expect(mediaApi.cancelUpload('media-99')).resolves.toBeUndefined();
    expect(postSpy).toHaveBeenCalledWith('/media/media-99/cancel');

    const uploadInit: UploadUrlResponse = {
      mediaId: 'media-100',
      uploadUrl: 'http://localhost:9000/circleup-media/obj?sig=1',
      requiredHeaders: { 'Content-Type': 'image/jpeg' },
      expiresAt: '2026-12-19T10:15:00Z',
      uploadStatus: 'PENDING',
    };

    postSpy
      .mockResolvedValueOnce({ data: uploadInit })
      .mockRejectedValueOnce(new Error('Cancel endpoint unavailable'));
    globalThis.fetch = vi.fn().mockResolvedValue(new Response(null, { status: 500 }));

    const file = new File(['data'], 'fail.jpg', { type: 'image/jpeg' });
    await expect(
      mediaApi.uploadMediaFile({ groupId: 'group-1', file }),
    ).rejects.toThrow(/HTTP 500/);

    expect(postSpy).toHaveBeenCalledWith('/media/media-100/cancel');
  });

  it('downloads from presigned URL via fetch without credentials and triggers anchor download with original filename', async () => {
    vi.useFakeTimers();
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(new Blob(['png-bytes'], { type: 'image/png' }), { status: 200 }),
    );
    globalThis.fetch = fetchMock;

    const createObjectUrlSpy = vi
      .spyOn(URL, 'createObjectURL')
      .mockReturnValue('blob:http://localhost:5173/mock-obj-url');
    const revokeObjectUrlSpy = vi
      .spyOn(URL, 'revokeObjectURL')
      .mockImplementation(() => undefined);
    const clickSpy = vi
      .spyOn(HTMLAnchorElement.prototype, 'click')
      .mockImplementation(() => undefined);

    const appendedAnchors: HTMLAnchorElement[] = [];
    const origAppend = document.body.appendChild.bind(document.body);
    vi.spyOn(document.body, 'appendChild').mockImplementation((node) => {
      if (node instanceof HTMLAnchorElement) {
        appendedAnchors.push(node);
      }
      return origAppend(node);
    });

    await downloadFileFromPresignedUrl(
      'http://localhost:9000/circleup-media/sunset.jpg?X-Amz-Signature=sig',
      'sunset.jpg',
    );

    expect(fetchMock).toHaveBeenCalledWith(
      'http://localhost:9000/circleup-media/sunset.jpg?X-Amz-Signature=sig',
      {
        method: 'GET',
        credentials: 'omit',
      },
    );
    expect(createObjectUrlSpy).toHaveBeenCalledTimes(1);
    expect(appendedAnchors).toHaveLength(1);
    expect(appendedAnchors[0].getAttribute('href')).toBe(
      'blob:http://localhost:5173/mock-obj-url',
    );
    expect(appendedAnchors[0].getAttribute('download')).toBe('sunset.jpg');
    expect(clickSpy).toHaveBeenCalledTimes(1);

    vi.advanceTimersByTime(1000);
    expect(revokeObjectUrlSpy).toHaveBeenCalledWith('blob:http://localhost:5173/mock-obj-url');
    vi.useRealTimers();
  });

  it('throws when presigned download GET fails', async () => {
    globalThis.fetch = vi.fn().mockResolvedValue(new Response(null, { status: 403 }));

    await expect(
      downloadFileFromPresignedUrl(
        'http://localhost:9000/circleup-media/sunset.jpg?sig=expired',
        'sunset.jpg',
      ),
    ).rejects.toThrow(/HTTP 403/);
  });
});
