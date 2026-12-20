import { ImageIcon } from '../../../shared/components/Icons';
import type { AlbumResponse, AlbumVisibility } from '../types/media';

interface AlbumCardProps {
  album: AlbumResponse;
  onSelect?: (album: AlbumResponse) => void;
  onDelete?: (album: AlbumResponse) => void;
  isDeleting?: boolean;
}

function formatVisibilityLabel(visibility: AlbumVisibility): string {
  return visibility === 'PRIVATE' ? 'Private' : 'Group Members';
}

function formatShortDate(isoTimestamp: string): string {
  const parsed = new Date(isoTimestamp);
  if (Number.isNaN(parsed.getTime())) {
    return isoTimestamp;
  }
  return parsed.toLocaleDateString();
}

export function AlbumCard({
  album,
  onSelect,
  onDelete,
  isDeleting = false,
}: AlbumCardProps) {
  const visibilityBadgeClass =
    album.visibility === 'PRIVATE'
      ? 'cu-badge cu-badge--warning'
      : 'cu-badge cu-badge--primary';

  return (
    <article
      className={onSelect ? 'cu-card cu-card--interactive' : 'cu-card'}
      aria-label={`Album ${album.title}`}
    >
      <div
        style={{
          display: 'flex',
          alignItems: 'flex-start',
          justifyContent: 'space-between',
          gap: '0.75rem',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.625rem', minWidth: 0 }}>
          <span
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              width: '2rem',
              height: '2rem',
              borderRadius: 'var(--cu-radius-sm)',
              backgroundColor: 'var(--cu-color-primary-soft)',
              color: 'var(--cu-color-primary)',
              flexShrink: 0,
            }}
            aria-hidden="true"
          >
            <ImageIcon size={16} />
          </span>
          <div style={{ minWidth: 0 }}>
            <h3
              style={{
                margin: 0,
                fontSize: '1rem',
                fontWeight: 600,
                overflow: 'hidden',
                textOverflow: 'ellipsis',
                whiteSpace: 'nowrap',
              }}
            >
              {album.title}
            </h3>
            <span className="cu-muted" style={{ fontSize: '0.75rem' }}>
              Updated {formatShortDate(album.updatedAt)}
            </span>
          </div>
        </div>

        <span className={visibilityBadgeClass}>{formatVisibilityLabel(album.visibility)}</span>
      </div>

      {album.description && (
        <p
          className="cu-muted"
          style={{
            margin: '0.75rem 0 0',
            fontSize: '0.875rem',
            lineHeight: 1.45,
          }}
        >
          {album.description}
        </p>
      )}

      {(onSelect || onDelete) && (
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'flex-end',
            gap: '0.5rem',
            marginTop: '1rem',
          }}
        >
          {onSelect && (
            <button
              type="button"
              className="cu-btn cu-btn--sm"
              onClick={() => onSelect(album)}
            >
              Open Album
            </button>
          )}
          {onDelete && (
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              onClick={() => onDelete(album)}
              disabled={isDeleting}
            >
              {isDeleting ? 'Deleting...' : 'Delete'}
            </button>
          )}
        </div>
      )}
    </article>
  );
}
