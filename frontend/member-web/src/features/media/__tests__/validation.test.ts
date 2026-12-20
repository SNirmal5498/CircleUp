import { describe, expect, it } from 'vitest';
import {
  MAX_IMAGE_FILE_SIZE_BYTES,
  formatFileSize,
  normalizeContentType,
  validateMediaFile,
} from '../utils/validation';

describe('media validation', () => {
  it('accepts JPEG, PNG, and WebP images within 10 MB', () => {
    expect(
      validateMediaFile({ name: 'photo.jpg', type: 'image/jpeg', size: 1024 }),
    ).toEqual({
      valid: true,
      contentType: 'image/jpeg',
      mediaType: 'IMAGE',
    });

    expect(
      validateMediaFile({ name: 'pic.png', type: 'image/png', size: 2048 }),
    ).toEqual({
      valid: true,
      contentType: 'image/png',
      mediaType: 'IMAGE',
    });

    expect(
      validateMediaFile({
        name: 'hero.webp',
        type: 'IMAGE/WEBP; charset=utf-8',
        size: MAX_IMAGE_FILE_SIZE_BYTES,
      }),
    ).toEqual({
      valid: true,
      contentType: 'image/webp',
      mediaType: 'IMAGE',
    });
  });

  it('rejects video uploads because backend video support is disabled', () => {
    const result = validateMediaFile({
      name: 'clip.mp4',
      type: 'video/mp4',
      size: 1024 * 1024,
    });

    expect(result.valid).toBe(false);
    if (!result.valid) {
      expect(result.error).toMatch(/video uploads are not currently enabled/i);
    }
  });

  it('rejects unsupported content types', () => {
    const result = validateMediaFile({
      name: 'doc.pdf',
      type: 'application/pdf',
      size: 1024,
    });

    expect(result.valid).toBe(false);
    if (!result.valid) {
      expect(result.error).toMatch(/only jpeg, png, and webp/i);
    }
  });

  it('rejects empty files and files exceeding 10 MB', () => {
    const emptyResult = validateMediaFile({
      name: 'empty.jpg',
      type: 'image/jpeg',
      size: 0,
    });
    expect(emptyResult.valid).toBe(false);

    const oversizedResult = validateMediaFile({
      name: 'huge.png',
      type: 'image/png',
      size: MAX_IMAGE_FILE_SIZE_BYTES + 1,
    });
    expect(oversizedResult.valid).toBe(false);
    if (!oversizedResult.valid) {
      expect(oversizedResult.error).toMatch(/10 mb/i);
    }
  });

  it('rejects blank or over-255-char filenames', () => {
    expect(
      validateMediaFile({ name: '   ', type: 'image/jpeg', size: 100 }).valid,
    ).toBe(false);
    expect(
      validateMediaFile({
        name: `${'a'.repeat(252)}.jpg`,
        type: 'image/jpeg',
        size: 100,
      }).valid,
    ).toBe(false);
  });

  it('normalizes content types and formats file sizes', () => {
    expect(normalizeContentType(' Image/PNG ; charset=binary ')).toBe('image/png');
    expect(formatFileSize(500)).toBe('500 B');
    expect(formatFileSize(2048)).toBe('2.0 KB');
    expect(formatFileSize(5 * 1024 * 1024)).toBe('5.0 MB');
  });
});
