import { httpClient } from '../../../shared/api/httpClient';
import type {
  AlbumResponse,
  CompleteUploadRequest,
  CreateAlbumRequest,
  CreateUploadUrlRequest,
  DownloadUrlResponse,
  MediaItemResponse,
  MediaPageParams,
  MediaPageResponse,
  MediaPagedResponse,
  UpdateAlbumRequest,
  UploadUrlResponse,
} from '../types/media';
import { validateMediaFile } from '../utils/validation';

export interface UploadMediaFileParams {
  groupId: string;
  albumId?: string;
  file: File;
  caption?: string;
}

function buildSanitizedUploadHeaders(
  requiredHeaders: Record<string, string> | undefined,
  fallbackContentType: string,
): Record<string, string> {
  const headers: Record<string, string> = {};
  if (requiredHeaders) {
    for (const [key, value] of Object.entries(requiredHeaders)) {
      if (key.toLowerCase() === 'authorization' || key.toLowerCase() === 'cookie') {
        continue;
      }
      headers[key] = value;
    }
  }
  const hasContentType = Object.keys(headers).some(
    (key) => key.toLowerCase() === 'content-type',
  );
  if (!hasContentType && fallbackContentType) {
    headers['Content-Type'] = fallbackContentType;
  }
  return headers;
}

/**
 * Uploads a file directly to a presigned MinIO PUT URL using native fetch.
 * Explicitly omits Authorization headers and application cookies (credentials: 'omit').
 */
export async function uploadFileToPresignedUrl(
  uploadUrl: string,
  file: Blob | File,
  requiredHeaders?: Record<string, string>,
): Promise<void> {
  const headers = buildSanitizedUploadHeaders(requiredHeaders, file.type);

  const response = await fetch(uploadUrl, {
    method: 'PUT',
    headers,
    body: file,
    credentials: 'omit',
  });

  if (!response.ok) {
    throw new Error(`Presigned upload failed with HTTP ${response.status}.`);
  }
}

/**
 * Downloads a file directly from a presigned MinIO GET URL as a Blob and triggers
 * a browser download with the specified original filename.
 * Explicitly omits Authorization headers and application cookies (credentials: 'omit').
 */
export async function downloadFileFromPresignedUrl(
  downloadUrl: string,
  filename: string,
): Promise<void> {
  const response = await fetch(downloadUrl, {
    method: 'GET',
    credentials: 'omit',
  });

  if (!response.ok) {
    throw new Error(`Presigned download failed with HTTP ${response.status}.`);
  }

  const blob = await response.blob();
  const objectUrl = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = objectUrl;
  anchor.download = filename.trim() || 'download';
  anchor.rel = 'noopener noreferrer';
  anchor.style.display = 'none';

  document.body.appendChild(anchor);
  try {
    anchor.click();
  } finally {
    document.body.removeChild(anchor);
    window.setTimeout(() => {
      URL.revokeObjectURL(objectUrl);
    }, 1000);
  }
}

export const mediaApi = {
  async createAlbum(payload: CreateAlbumRequest): Promise<AlbumResponse> {
    const { data } = await httpClient.post<AlbumResponse>('/media/albums', payload);
    return data;
  },

  async listGroupAlbums(groupId: string): Promise<AlbumResponse[]> {
    const { data } = await httpClient.get<AlbumResponse[]>(
      `/media/groups/${encodeURIComponent(groupId)}/albums`,
    );
    return data;
  },

  async getAlbumById(albumId: string): Promise<AlbumResponse> {
    const { data } = await httpClient.get<AlbumResponse>(
      `/media/albums/${encodeURIComponent(albumId)}`,
    );
    return data;
  },

  async updateAlbum(albumId: string, payload: UpdateAlbumRequest): Promise<AlbumResponse> {
    const { data } = await httpClient.patch<AlbumResponse>(
      `/media/albums/${encodeURIComponent(albumId)}`,
      payload,
    );
    return data;
  },

  async deleteAlbum(albumId: string): Promise<void> {
    await httpClient.delete(`/media/albums/${encodeURIComponent(albumId)}`);
  },

  async createUploadUrl(payload: CreateUploadUrlRequest): Promise<UploadUrlResponse> {
    const { data } = await httpClient.post<UploadUrlResponse>('/media/upload-url', payload);
    return data;
  },

  async completeUpload(payload: CompleteUploadRequest): Promise<MediaItemResponse> {
    const { data } = await httpClient.post<MediaItemResponse>('/media/complete', payload);
    return data;
  },

  async cancelUpload(mediaId: string): Promise<void> {
    await httpClient.post(`/media/${encodeURIComponent(mediaId)}/cancel`);
  },

  async listGroupMedia(
    groupId: string,
    params?: MediaPageParams,
  ): Promise<MediaPagedResponse<MediaItemResponse>> {
    const { data } = await httpClient.get<MediaPagedResponse<MediaItemResponse>>(
      `/media/groups/${encodeURIComponent(groupId)}/items`,
      { params },
    );
    return data;
  },

  async listAlbumMedia(
    albumId: string,
    params?: MediaPageParams,
  ): Promise<MediaPageResponse<MediaItemResponse>> {
    const { data } = await httpClient.get<MediaPageResponse<MediaItemResponse>>(
      `/media/albums/${encodeURIComponent(albumId)}/items`,
      { params },
    );
    return data;
  },

  async getMediaItem(mediaId: string): Promise<MediaItemResponse> {
    const { data } = await httpClient.get<MediaItemResponse>(
      `/media/${encodeURIComponent(mediaId)}`,
    );
    return data;
  },

  async getMediaItemByAlias(mediaId: string): Promise<MediaItemResponse> {
    const { data } = await httpClient.get<MediaItemResponse>(
      `/media/items/${encodeURIComponent(mediaId)}`,
    );
    return data;
  },

  async getDownloadUrl(mediaId: string): Promise<DownloadUrlResponse> {
    const { data } = await httpClient.get<DownloadUrlResponse>(
      `/media/${encodeURIComponent(mediaId)}/download-url`,
    );
    return data;
  },

  async deleteMediaItem(mediaId: string): Promise<void> {
    await httpClient.delete(`/media/${encodeURIComponent(mediaId)}`);
  },

  uploadFileToPresignedUrl,

  /**
   * Executes the full 3-stage upload flow:
   * 1. Validate locally & request presigned PUT URL from Media Service.
   * 2. Upload binary file directly to MinIO without JWT or cookies.
   * 3. Confirm upload completion with Media Service.
   */
  async uploadMediaFile({
    groupId,
    albumId,
    file,
    caption,
  }: UploadMediaFileParams): Promise<MediaItemResponse> {
    const validation = validateMediaFile(file);
    if (!validation.valid) {
      throw new Error(validation.error);
    }

    const trimmedCaption = caption?.trim();
    const uploadInit = await mediaApi.createUploadUrl({
      groupId,
      ...(albumId ? { albumId } : {}),
      originalFilename: file.name.trim(),
      contentType: validation.contentType,
      fileSizeBytes: file.size,
      mediaType: validation.mediaType,
      ...(trimmedCaption ? { caption: trimmedCaption } : {}),
    });

    try {
      await uploadFileToPresignedUrl(
        uploadInit.uploadUrl,
        file,
        uploadInit.requiredHeaders,
      );
    } catch (uploadError) {
      try {
        await mediaApi.cancelUpload(uploadInit.mediaId);
      } catch {
        // Best-effort cleanup so original upload failure is never masked.
      }
      throw uploadError;
    }

    return mediaApi.completeUpload({ mediaId: uploadInit.mediaId });
  },
};
