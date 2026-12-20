export const ALLOWED_IMAGE_CONTENT_TYPES = [
  'image/jpeg',
  'image/png',
  'image/webp',
] as const;

export type AllowedImageContentType = (typeof ALLOWED_IMAGE_CONTENT_TYPES)[number];

export const MAX_IMAGE_FILE_SIZE_BYTES = 10 * 1024 * 1024; // 10 MB
export const MAX_FILENAME_LENGTH = 255;
export const MAX_CAPTION_LENGTH = 500;
export const MAX_ALBUM_TITLE_LENGTH = 150;
export const MAX_ALBUM_DESCRIPTION_LENGTH = 1000;

export const ALLOWED_IMAGE_ACCEPT_ATTRIBUTE = ALLOWED_IMAGE_CONTENT_TYPES.join(',');

export type MediaFileValidationResult =
  | {
      valid: true;
      contentType: AllowedImageContentType;
      mediaType: 'IMAGE';
    }
  | {
      valid: false;
      error: string;
    };

export interface FileMetadataLike {
  name: string;
  type: string;
  size: number;
}

/**
 * Normalizes a MIME content type by stripping parameters (e.g. charset), trimming, and lowercasing.
 */
export function normalizeContentType(contentType: string | null | undefined): string {
  if (!contentType) {
    return '';
  }
  const semicolonIndex = contentType.indexOf(';');
  const baseType = semicolonIndex >= 0 ? contentType.slice(0, semicolonIndex) : contentType;
  return baseType.trim().toLowerCase();
}

export function isAllowedImageContentType(value: string): value is AllowedImageContentType {
  return (ALLOWED_IMAGE_CONTENT_TYPES as readonly string[]).includes(value);
}

/**
 * Validates a selected file against current Media Service backend upload rules:
 * - Only JPEG, PNG, and WebP images are allowed.
 * - Video uploads are disabled because the backend currently rejects them.
 * - Maximum image size is 10 MB.
 */
export function validateMediaFile(file: FileMetadataLike): MediaFileValidationResult {
  const filename = file.name.trim();
  if (filename.length === 0) {
    return { valid: false, error: 'Selected file must have a valid filename.' };
  }
  if (filename.length > MAX_FILENAME_LENGTH) {
    return {
      valid: false,
      error: `Filename must not exceed ${MAX_FILENAME_LENGTH} characters.`,
    };
  }

  const normalizedType = normalizeContentType(file.type);
  if (normalizedType.startsWith('video/')) {
    return {
      valid: false,
      error: 'Video uploads are not currently enabled. Please select a JPEG, PNG, or WebP image.',
    };
  }

  if (!isAllowedImageContentType(normalizedType)) {
    return {
      valid: false,
      error: 'Unsupported file type. Only JPEG, PNG, and WebP images are allowed.',
    };
  }

  if (!Number.isFinite(file.size) || file.size <= 0) {
    return { valid: false, error: 'File must not be empty.' };
  }

  if (file.size > MAX_IMAGE_FILE_SIZE_BYTES) {
    return {
      valid: false,
      error: 'Image size must not exceed 10 MB.',
    };
  }

  return {
    valid: true,
    contentType: normalizedType,
    mediaType: 'IMAGE',
  };
}

export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) {
    return '0 B';
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  const kb = bytes / 1024;
  if (kb < 1024) {
    return `${kb.toFixed(1)} KB`;
  }
  const mb = kb / 1024;
  return `${mb.toFixed(1)} MB`;
}
