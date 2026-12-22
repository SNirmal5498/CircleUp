import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiClientError } from '../../../shared/api/apiError';
import { PageHeader } from '../../../shared/components/PageHeader';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import {
  downloadFileFromPresignedUrl,
  mediaApi,
  uploadFileToPresignedUrl,
} from '../api/mediaApi';
import { MediaGrid } from '../components/MediaGrid';
import { UploadDropzone } from '../components/UploadDropzone';
import type { AlbumResponse, MediaItemResponse } from '../types/media';
import { validateMediaFile } from '../utils/validation';

const PAGE_SIZE = 12;

type UploadStage = 'idle' | 'initiating' | 'uploading' | 'completing';

function getUploadStageMessage(stage: UploadStage): string {
  switch (stage) {
    case 'initiating':
      return 'Step 1/3: Requesting upload URL...';
    case 'uploading':
      return 'Step 2/3: Uploading image to storage...';
    case 'completing':
      return 'Step 3/3: Completing upload verification...';
    default:
      return '';
  }
}

function presentMediaError(error: unknown, fallback: string): {
  title: string;
  message: string;
  tone: 'warning' | 'danger';
} {
  if (error instanceof ApiClientError) {
    if (error.status === 403) {
      return {
        title: 'Access denied',
        message: error.message || 'You do not have permission to view or modify this album.',
        tone: 'danger',
      };
    }
    if (error.status === 404) {
      return {
        title: 'Not found',
        message: error.message || 'The requested album or media item was not found.',
        tone: 'warning',
      };
    }
    if (error.status === 409) {
      return {
        title: 'Conflict',
        message: error.message || 'This media item is not ready for the requested operation.',
        tone: 'warning',
      };
    }
    if (error.status === 503) {
      return {
        title: 'Service unavailable',
        message:
          error.message ||
          'Group membership verification or media storage is currently unavailable.',
        tone: 'warning',
      };
    }
    return {
      title: 'Request failed',
      message: error.message || fallback,
      tone: 'danger',
    };
  }
  return {
    title: 'Request failed',
    message: error instanceof Error ? error.message : fallback,
    tone: 'danger',
  };
}

export function AlbumDetailPage() {
  const { albumId = '' } = useParams<{ albumId: string }>();

  const [album, setAlbum] = useState<AlbumResponse | null>(null);
  const [items, setItems] = useState<MediaItemResponse[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);

  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<{
    title: string;
    message: string;
    tone: 'warning' | 'danger';
  } | null>(null);

  const [uploadStage, setUploadStage] = useState<UploadStage>('idle');
  const [actionError, setActionError] = useState<{
    title: string;
    message: string;
    tone: 'warning' | 'danger';
  } | null>(null);
  const [deletingMediaId, setDeletingMediaId] = useState<string | null>(null);
  const [preview, setPreview] = useState<{
    item: MediaItemResponse;
    url: string;
    expiresAt: string;
  } | null>(null);

  const loadAlbumAndItems = useCallback(
    async (targetPage: number) => {
      if (!albumId) {
        setIsLoading(false);
        setLoadError({
          title: 'Invalid album',
          message: 'Album ID is missing from the URL.',
          tone: 'warning',
        });
        return;
      }

      setIsLoading(true);
      setLoadError(null);
      try {
        const [albumData, itemsPage] = await Promise.all([
          mediaApi.getAlbumById(albumId),
          mediaApi.listAlbumMedia(albumId, { page: targetPage, size: PAGE_SIZE }),
        ]);
        setAlbum(albumData);
        setItems(itemsPage.content);
        setPage(itemsPage.page);
        setTotalPages(itemsPage.totalPages);
        setTotalElements(itemsPage.totalElements);
      } catch (error) {
        setLoadError(presentMediaError(error, 'Unable to load album details.'));
      } finally {
        setIsLoading(false);
      }
    },
    [albumId],
  );

  useEffect(() => {
    if (!albumId) {
      return;
    }
    let cancelled = false;
    void Promise.all([
      mediaApi.getAlbumById(albumId),
      mediaApi.listAlbumMedia(albumId, { page: 0, size: PAGE_SIZE }),
    ])
      .then(([albumData, itemsPage]) => {
        if (!cancelled) {
          setAlbum(albumData);
          setItems(itemsPage.content);
          setPage(itemsPage.page);
          setTotalPages(itemsPage.totalPages);
          setTotalElements(itemsPage.totalElements);
          setLoadError(null);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setLoadError(presentMediaError(error, 'Unable to load album details.'));
        }
      })
      .finally(() => {
        if (!cancelled) {
          setIsLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [albumId]);

  async function handleUpload(file: File, caption?: string) {
    if (!album) {
      return;
    }
    const validation = validateMediaFile(file);
    if (!validation.valid) {
      setActionError({
        title: 'Invalid file',
        message: validation.error,
        tone: 'warning',
      });
      return;
    }

    setActionError(null);

    let mediaId: string;
    let uploadUrl: string;
    let requiredHeaders: Record<string, string>;

    setUploadStage('initiating');
    try {
      const init = await mediaApi.createUploadUrl({
        groupId: album.groupId,
        albumId: album.id,
        originalFilename: file.name.trim(),
        contentType: validation.contentType,
        fileSizeBytes: file.size,
        mediaType: validation.mediaType,
        ...(caption ? { caption } : {}),
      });
      mediaId = init.mediaId;
      uploadUrl = init.uploadUrl;
      requiredHeaders = init.requiredHeaders;
    } catch (error) {
      setUploadStage('idle');
      setActionError(
        presentMediaError(error, 'Failed to initiate upload with Media Service.'),
      );
      return;
    }

    setUploadStage('uploading');
    try {
      await uploadFileToPresignedUrl(uploadUrl, file, requiredHeaders);
    } catch (error) {
      try {
        await mediaApi.cancelUpload(mediaId);
      } catch {
        // Best-effort cleanup so the original upload failure remains visible.
      }
      setUploadStage('idle');
      setActionError(
        presentMediaError(error, 'Failed to upload file directly to object storage.'),
      );
      return;
    }

    setUploadStage('completing');
    try {
      await mediaApi.completeUpload({ mediaId });
      setUploadStage('idle');
      await loadAlbumAndItems(0);
    } catch (error) {
      setUploadStage('idle');
      setActionError(
        presentMediaError(error, 'Failed to complete upload verification.'),
      );
    }
  }

  async function handleView(item: MediaItemResponse) {
    setActionError(null);
    try {
      const download = await mediaApi.getDownloadUrl(item.id);
      setPreview({
        item,
        url: download.downloadUrl,
        expiresAt: download.expiresAt,
      });
    } catch (error) {
      setActionError(presentMediaError(error, 'Unable to load preview URL.'));
    }
  }

  async function handleDownload(item: MediaItemResponse) {
    setActionError(null);
    try {
      const download = await mediaApi.getDownloadUrl(item.id);
      await downloadFileFromPresignedUrl(download.downloadUrl, item.originalFilename);
    } catch (error) {
      setActionError(presentMediaError(error, 'Unable to download media file.'));
    }
  }

  async function handleDelete(item: MediaItemResponse) {
    if (!window.confirm(`Delete "${item.originalFilename}"?`)) {
      return;
    }
    setActionError(null);
    setDeletingMediaId(item.id);
    try {
      await mediaApi.deleteMediaItem(item.id);
      if (preview?.item.id === item.id) {
        setPreview(null);
      }
      await loadAlbumAndItems(page);
    } catch (error) {
      setActionError(presentMediaError(error, 'Unable to delete media item.'));
    } finally {
      setDeletingMediaId(null);
    }
  }

  const backHref = album ? `/media?groupId=${encodeURIComponent(album.groupId)}` : '/media';

  return (
    <div className="cu-stack">
      <PageHeader
        title={album ? album.title : 'Album Details'}
        subtitle={
          album?.description ??
          (album ? `${totalElements} ready media item(s)` : 'Inspecting album media')
        }
        actions={
          <Link to={backHref} className="cu-btn cu-btn--sm">
            Back to Albums
          </Link>
        }
      />

      {isLoading && (
        <StatusNotice title="Loading album" message="Fetching album metadata and media..." />
      )}

      {!isLoading && loadError && (
        <div className="cu-stack">
          <StatusNotice
            title={loadError.title}
            message={loadError.message}
            tone={loadError.tone}
          />
          <div>
            <button
              type="button"
              className="cu-btn cu-btn--sm"
              onClick={() => void loadAlbumAndItems(page)}
            >
              Retry
            </button>
          </div>
        </div>
      )}

      {!isLoading && !loadError && album && (
        <>
          <UploadDropzone
            onUpload={handleUpload}
            isUploading={uploadStage !== 'idle'}
          />

          {uploadStage !== 'idle' && (
            <StatusNotice
              title="Uploading media"
              message={getUploadStageMessage(uploadStage)}
            />
          )}

          {actionError && (
            <StatusNotice
              title={actionError.title}
              message={actionError.message}
              tone={actionError.tone}
            />
          )}

          {preview && (
            <section className="cu-card" aria-label="Media preview">
              <div
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  marginBottom: '0.75rem',
                }}
              >
                <strong>{preview.item.originalFilename}</strong>
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  onClick={() => setPreview(null)}
                >
                  Close Preview
                </button>
              </div>
              <img
                src={preview.url}
                alt={preview.item.originalFilename}
                style={{
                  maxWidth: '100%',
                  maxHeight: '420px',
                  borderRadius: 'var(--cu-radius-md)',
                  objectFit: 'contain',
                }}
              />
            </section>
          )}

          <MediaGrid
            items={items}
            onView={(item) => void handleView(item)}
            onDownload={(item) => void handleDownload(item)}
            onDelete={(item) => void handleDelete(item)}
            deletingMediaId={deletingMediaId}
          />

          {totalPages > 1 && (
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
              }}
            >
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                disabled={page <= 0}
                onClick={() => void loadAlbumAndItems(page - 1)}
              >
                Previous
              </button>
              <span className="cu-muted" style={{ fontSize: '0.875rem' }}>
                Page {page + 1} of {totalPages}
              </span>
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                disabled={page + 1 >= totalPages}
                onClick={() => void loadAlbumAndItems(page + 1)}
              >
                Next
              </button>
            </div>
          )}
        </>
      )}
    </div>
  );
}
