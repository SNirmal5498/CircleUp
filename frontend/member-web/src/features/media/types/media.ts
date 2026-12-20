import type { PaginatedResponse } from '../../../shared/types/api';

export type AlbumVisibility = 'GROUP_MEMBERS' | 'PRIVATE';

export type MediaType = 'IMAGE' | 'VIDEO';

export type UploadStatus = 'PENDING' | 'READY' | 'FAILED';

export interface CreateAlbumRequest {
  groupId: string;
  title: string;
  description?: string;
  visibility?: AlbumVisibility;
}

export interface UpdateAlbumRequest {
  title?: string;
  description?: string | null;
  visibility?: AlbumVisibility;
}

export interface AlbumResponse {
  id: string;
  groupId: string;
  createdBy: string;
  title: string;
  description: string | null;
  visibility: AlbumVisibility;
  createdAt: string;
  updatedAt: string;
}

export interface CreateUploadUrlRequest {
  groupId: string;
  albumId?: string;
  originalFilename: string;
  contentType: string;
  fileSizeBytes: number;
  mediaType: MediaType;
  caption?: string;
}

export interface UploadUrlResponse {
  mediaId: string;
  uploadUrl: string;
  requiredHeaders: Record<string, string>;
  expiresAt: string;
  uploadStatus: UploadStatus;
}

export interface CompleteUploadRequest {
  mediaId: string;
}

export interface MediaItemResponse {
  id: string;
  albumId: string | null;
  groupId: string;
  uploadedBy: string;
  mediaType: MediaType;
  originalFilename: string;
  contentType: string;
  fileSizeBytes: number;
  uploadStatus: UploadStatus;
  caption: string | null;
  createdAt: string;
}

export interface DownloadUrlResponse {
  mediaId: string;
  downloadUrl: string;
  expiresAt: string;
}

export interface MediaPageParams {
  page?: number;
  size?: number;
}

/**
 * Spring-style page envelope returned by GET /api/media/albums/{albumId}/items.
 */
export interface MediaPageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/**
 * Standard CircleUp paginated envelope returned by GET /api/media/groups/{groupId}/items.
 */
export type MediaPagedResponse<T> = PaginatedResponse<T>;
