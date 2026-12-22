import { useCallback, useEffect, useId, useState, type FormEvent } from 'react';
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
import type {
  AlbumResponse,
  AlbumVisibility,
  MediaItemResponse,
  UpdateAlbumRequest,
} from '../types/media';
import {
  MAX_ALBUM_DESCRIPTION_LENGTH,
  MAX_ALBUM_TITLE_LENGTH,
  validateMediaFile,
} from '../utils/validation';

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
  const [showEditForm, setShowEditForm] = useState(false);
  const [editTitle, setEditTitle] = useState('');
  const [editDescription, setEditDescription] = useState('');
  const [editVisibility, setEditVisibility] = useState<AlbumVisibility>('GROUP_MEMBERS');
  const [editError, setEditError] = useState<string | null>(null);
  const [editSuccess, setEditSuccess] = useState<string | null>(null);
  const [isSavingAlbum, setIsSavingAlbum] = useState(false);
  const editTitleId = useId();
  const editDescId = useId();
  const editVisId = useId();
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

  function openEditForm() {
    if (!album) {
      return;
    }
    setEditTitle(album.title);
    setEditDescription(album.description ?? '');
    setEditVisibility(album.visibility);
    setEditError(null);
    setEditSuccess(null);
    setShowEditForm((prev) => !prev);
  }

  async function handleSaveAlbum(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!album) {
      return;
    }
    const trimmedTitle = editTitle.trim();
    const trimmedDesc = editDescription.trim();
    if (!trimmedTitle) {
      setEditError('Album title is required.');
      return;
    }
    if (trimmedTitle.length > MAX_ALBUM_TITLE_LENGTH) {
      setEditError(`Title must not exceed ${MAX_ALBUM_TITLE_LENGTH} characters.`);
      return;
    }
    if (trimmedDesc.length > MAX_ALBUM_DESCRIPTION_LENGTH) {
      setEditError(
        `Description must not exceed ${MAX_ALBUM_DESCRIPTION_LENGTH} characters.`,
      );
      return;
    }

    const payload: UpdateAlbumRequest = {};
    if (trimmedTitle !== album.title) {
      payload.title = trimmedTitle;
    }
    const currentDesc = album.description ?? '';
    if (trimmedDesc !== currentDesc) {
      payload.description = trimmedDesc.length > 0 ? trimmedDesc : null;
    }
    if (editVisibility !== album.visibility) {
      payload.visibility = editVisibility;
    }

    if (Object.keys(payload).length === 0) {
      setShowEditForm(false);
      setEditError(null);
      setEditSuccess('No changes were made.');
      return;
    }

    setEditError(null);
    setEditSuccess(null);
    setIsSavingAlbum(true);
    try {
      const updated = await mediaApi.updateAlbum(album.id, payload);
      setAlbum(updated);
      setShowEditForm(false);
      setEditSuccess('Album details updated.');
    } catch (error) {
      setEditError(presentMediaError(error, 'Unable to update album.').message);
    } finally {
      setIsSavingAlbum(false);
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
          <div style={{ display: 'flex', gap: '0.5rem' }}>
            {album && (
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                onClick={openEditForm}
              >
                {showEditForm ? 'Cancel Edit' : 'Edit Album'}
              </button>
            )}
            <Link to={backHref} className="cu-btn cu-btn--sm">
              Back to Albums
            </Link>
          </div>
        }
      />

      {editSuccess && !showEditForm && (
        <StatusNotice title="Album updated" message={editSuccess} />
      )}

      {showEditForm && album && (
        <section className="cu-card" aria-label="Edit album">
          <h2 className="cu-panel-title" style={{ marginTop: 0 }}>
            Edit Album
          </h2>
          {editError && (
            <StatusNotice title="Could not update album" message={editError} tone="danger" />
          )}
          <form onSubmit={(event) => void handleSaveAlbum(event)} className="cu-stack">
            <div className="cu-field">
              <label htmlFor={editTitleId} className="cu-field-hint">
                Album Title
              </label>
              <input
                id={editTitleId}
                type="text"
                className="cu-input"
                maxLength={MAX_ALBUM_TITLE_LENGTH}
                value={editTitle}
                onChange={(event) => setEditTitle(event.target.value)}
                disabled={isSavingAlbum}
              />
            </div>

            <div className="cu-field">
              <label htmlFor={editDescId} className="cu-field-hint">
                Album Description
              </label>
              <input
                id={editDescId}
                type="text"
                className="cu-input"
                maxLength={MAX_ALBUM_DESCRIPTION_LENGTH}
                value={editDescription}
                onChange={(event) => setEditDescription(event.target.value)}
                disabled={isSavingAlbum}
              />
            </div>

            <div className="cu-field">
              <label htmlFor={editVisId} className="cu-field-hint">
                Album Visibility
              </label>
              <select
                id={editVisId}
                className="cu-input"
                value={editVisibility}
                onChange={(event) => setEditVisibility(event.target.value as AlbumVisibility)}
                disabled={isSavingAlbum}
              >
                <option value="GROUP_MEMBERS">Group Members</option>
                <option value="PRIVATE">Private (Only me &amp; admins)</option>
              </select>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button
                type="button"
                className="cu-btn cu-btn--ghost"
                onClick={() => setShowEditForm(false)}
                disabled={isSavingAlbum}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="cu-btn cu-btn--primary"
                disabled={isSavingAlbum}
              >
                {isSavingAlbum ? 'Saving...' : 'Save Changes'}
              </button>
            </div>
          </form>
        </section>
      )}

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
