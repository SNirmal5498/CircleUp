import { EmptyState } from '../../../shared/components/EmptyState';
import { ImageIcon } from '../../../shared/components/Icons';
import type { MediaItemResponse, UploadStatus } from '../types/media';
import { formatFileSize } from '../utils/validation';

interface MediaGridProps {
  items: MediaItemResponse[];
  onView?: (item: MediaItemResponse) => void;
  onDownload?: (item: MediaItemResponse) => void;
  onDelete?: (item: MediaItemResponse) => void;
  deletingMediaId?: string | null;
  emptyTitle?: string;
  emptyDescription?: string;
}

function getStatusBadgeClass(status: UploadStatus): string {
  switch (status) {
    case 'READY':
      return 'cu-badge cu-badge--success';
    case 'PENDING':
      return 'cu-badge cu-badge--warning';
    case 'FAILED':
      return 'cu-badge cu-badge--danger';
  }
}

export function MediaGrid({
  items,
  onView,
  onDownload,
  onDelete,
  deletingMediaId = null,
  emptyTitle = 'No media items yet',
  emptyDescription = 'Upload JPEG, PNG, or WebP photos to share moments with your group.',
}: MediaGridProps) {
  if (items.length === 0) {
    return (
      <EmptyState
        icon={<ImageIcon size={22} />}
        title={emptyTitle}
        description={emptyDescription}
      />
    );
  }

  return (
    <div
      style={{
        display: 'grid',
        gridTemplateColumns: 'repeat(auto-fill, minmax(240px, 1fr))',
        gap: 'var(--cu-space-4)',
      }}
      role="list"
      aria-label="Media items"
    >
      {items.map((item) => {
        const isReady = item.uploadStatus === 'READY';
        const isDeleting = deletingMediaId === item.id;

        return (
          <article
            key={item.id}
            className="cu-card cu-card--compact"
            role="listitem"
            aria-label={item.originalFilename}
          >
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: '0.5rem',
                marginBottom: '0.5rem',
              }}
            >
              <span className="cu-badge">{item.contentType}</span>
              <span className={getStatusBadgeClass(item.uploadStatus)}>
                {item.uploadStatus}
              </span>
            </div>

            <h3
              style={{
                margin: 0,
                fontSize: '0.9375rem',
                fontWeight: 600,
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
              }}
              title={item.originalFilename}
            >
              {item.originalFilename}
            </h3>

            <p className="cu-muted" style={{ margin: '0.25rem 0 0', fontSize: '0.8125rem' }}>
              {formatFileSize(item.fileSizeBytes)}
            </p>

            {item.caption && (
              <p
                style={{
                  margin: '0.5rem 0 0',
                  fontSize: '0.875rem',
                  color: 'var(--cu-color-text)',
                }}
              >
                {item.caption}
              </p>
            )}

            {(onView || onDownload || onDelete) && (
              <div
                style={{
                  display: 'flex',
                  flexWrap: 'wrap',
                  gap: '0.5rem',
                  marginTop: '0.875rem',
                }}
              >
                {onView && (
                  <button
                    type="button"
                    className="cu-btn cu-btn--sm"
                    disabled={!isReady}
                    onClick={() => onView(item)}
                  >
                    View
                  </button>
                )}
                {onDownload && (
                  <button
                    type="button"
                    className="cu-btn cu-btn--sm"
                    disabled={!isReady}
                    onClick={() => onDownload(item)}
                  >
                    Download
                  </button>
                )}
                {onDelete && (
                  <button
                    type="button"
                    className="cu-btn cu-btn--ghost cu-btn--sm"
                    disabled={isDeleting}
                    onClick={() => onDelete(item)}
                  >
                    {isDeleting ? 'Deleting...' : 'Delete'}
                  </button>
                )}
              </div>
            )}
          </article>
        );
      })}
    </div>
  );
}
