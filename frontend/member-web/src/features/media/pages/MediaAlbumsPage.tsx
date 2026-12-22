import { useCallback, useContext, useEffect, useId, useState, type FormEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import { AuthContext } from '../../../app/providers/authContext';
import { ApiClientError } from '../../../shared/api/apiError';
import { EmptyState } from '../../../shared/components/EmptyState';
import { ImageIcon } from '../../../shared/components/Icons';
import { PageHeader } from '../../../shared/components/PageHeader';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { groupsApi } from '../../groups/api/groupsApi';
import type { GroupSummary } from '../../groups/types';
import { mediaApi } from '../api/mediaApi';
import { AlbumCard } from '../components/AlbumCard';
import type { AlbumResponse, AlbumVisibility } from '../types/media';
import {
  MAX_ALBUM_DESCRIPTION_LENGTH,
  MAX_ALBUM_TITLE_LENGTH,
} from '../utils/validation';

const UUID_REGEX =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

interface MediaAlbumsPageProps {
  initialGroupId?: string;
}

function presentAlbumsError(error: unknown, fallback: string): {
  title: string;
  message: string;
  tone: 'warning' | 'danger';
} {
  if (error instanceof ApiClientError) {
    if (error.status === 403) {
      return {
        title: 'Access denied',
        message: error.message || 'You are not a member of this group or lack permission.',
        tone: 'danger',
      };
    }
    if (error.status === 409) {
      return {
        title: 'Action blocked',
        message:
          error.message ||
          'Album cannot be deleted while it still contains media items.',
        tone: 'warning',
      };
    }
    if (error.status === 503) {
      return {
        title: 'Service unavailable',
        message:
          error.message ||
          'Group membership verification is currently unavailable.',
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

export function MediaAlbumsPage({ initialGroupId }: MediaAlbumsPageProps) {
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const auth = useContext(AuthContext);
  const authenticatedUserId = auth?.user?.id?.trim() ? auth.user.id : null;
  const groupSelectId = useId();
  const groupInputId = useId();
  const titleInputId = useId();
  const descInputId = useId();
  const visibilityInputId = useId();

  const queryGroupId = searchParams.get('groupId')?.trim() ?? '';
  const resolvedInitialGroup = initialGroupId?.trim() || queryGroupId;

  const [groups, setGroups] = useState<GroupSummary[]>([]);
  const [groupsLoadedFor, setGroupsLoadedFor] = useState<string | null>(null);
  const [groupsError, setGroupsError] = useState<string | null>(null);

  const [groupInput, setGroupInput] = useState(resolvedInitialGroup);
  const [activeGroupId, setActiveGroupId] = useState(resolvedInitialGroup);
  const [groupInputError, setGroupInputError] = useState<string | null>(null);

  const isLoadingGroups =
    Boolean(authenticatedUserId) && groupsLoadedFor !== authenticatedUserId;

  useEffect(() => {
    if (!authenticatedUserId) {
      return;
    }
    let cancelled = false;
    groupsApi
      .listGroupsForMember(authenticatedUserId)
      .then((loaded) => {
        if (!cancelled) {
          setGroups(Array.isArray(loaded) ? loaded : []);
          setGroupsError(null);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setGroups([]);
          setGroupsError(
            error instanceof Error && error.message
              ? error.message
              : 'Unable to load your groups.',
          );
        }
      })
      .finally(() => {
        if (!cancelled) {
          setGroupsLoadedFor(authenticatedUserId);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [authenticatedUserId]);

  const [albums, setAlbums] = useState<AlbumResponse[]>([]);
  const [isLoading, setIsLoading] = useState(Boolean(resolvedInitialGroup));
  const [loadError, setLoadError] = useState<{
    title: string;
    message: string;
    tone: 'warning' | 'danger';
  } | null>(null);
  const [actionError, setActionError] = useState<{
    title: string;
    message: string;
    tone: 'warning' | 'danger';
  } | null>(null);

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [visibility, setVisibility] = useState<AlbumVisibility>('GROUP_MEMBERS');
  const [formError, setFormError] = useState<string | null>(null);
  const [isCreating, setIsCreating] = useState(false);
  const [deletingAlbumId, setDeletingAlbumId] = useState<string | null>(null);

  const fetchAlbums = useCallback(async (groupId: string) => {
    if (!groupId) {
      return;
    }
    setIsLoading(true);
    setLoadError(null);
    try {
      const data = await mediaApi.listGroupAlbums(groupId);
      setAlbums(data);
    } catch (error) {
      setAlbums([]);
      setLoadError(presentAlbumsError(error, 'Unable to load albums for this group.'));
    } finally {
      setIsLoading(false);
    }
  }, []);

  useEffect(() => {
    if (!activeGroupId) {
      return;
    }
    let cancelled = false;
    void mediaApi
      .listGroupAlbums(activeGroupId)
      .then((data) => {
        if (!cancelled) {
          setAlbums(data);
          setLoadError(null);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          setAlbums([]);
          setLoadError(presentAlbumsError(error, 'Unable to load albums for this group.'));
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
  }, [activeGroupId]);

  function handleSelectGroup(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = groupInput.trim();
    if (!UUID_REGEX.test(trimmed)) {
      setGroupInputError('Please enter a valid group UUID.');
      return;
    }
    setGroupInputError(null);
    setActionError(null);
    if (trimmed === activeGroupId) {
      void fetchAlbums(trimmed);
      return;
    }
    setIsLoading(true);
    setLoadError(null);
    setActiveGroupId(trimmed);
    setSearchParams({ groupId: trimmed });
  }

  async function handleCreateAlbum(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!activeGroupId) {
      return;
    }
    const trimmedTitle = title.trim();
    const trimmedDesc = description.trim();
    if (!trimmedTitle) {
      setFormError('Album title is required.');
      return;
    }
    if (trimmedTitle.length > MAX_ALBUM_TITLE_LENGTH) {
      setFormError(`Title must not exceed ${MAX_ALBUM_TITLE_LENGTH} characters.`);
      return;
    }
    if (trimmedDesc.length > MAX_ALBUM_DESCRIPTION_LENGTH) {
      setFormError(
        `Description must not exceed ${MAX_ALBUM_DESCRIPTION_LENGTH} characters.`,
      );
      return;
    }

    setFormError(null);
    setActionError(null);
    setIsCreating(true);
    try {
      const created = await mediaApi.createAlbum({
        groupId: activeGroupId,
        title: trimmedTitle,
        ...(trimmedDesc ? { description: trimmedDesc } : {}),
        visibility,
      });
      setAlbums((prev) => [created, ...prev]);
      setTitle('');
      setDescription('');
      setVisibility('GROUP_MEMBERS');
      setShowCreateForm(false);
    } catch (error) {
      setActionError(presentAlbumsError(error, 'Unable to create album.'));
    } finally {
      setIsCreating(false);
    }
  }

  async function handleDeleteAlbum(album: AlbumResponse) {
    if (!window.confirm(`Delete album "${album.title}"? Empty albums only.`)) {
      return;
    }
    setActionError(null);
    setDeletingAlbumId(album.id);
    try {
      await mediaApi.deleteAlbum(album.id);
      setAlbums((prev) => prev.filter((item) => item.id !== album.id));
    } catch (error) {
      setActionError(presentAlbumsError(error, 'Unable to delete album.'));
    } finally {
      setDeletingAlbumId(null);
    }
  }

  return (
    <div className="cu-stack">
      <PageHeader
        title="Media Albums"
        subtitle="Browse shared group albums, create new collections, and upload photos."
        actions={
          activeGroupId ? (
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              onClick={() => setShowCreateForm((prev) => !prev)}
            >
              {showCreateForm ? 'Cancel' : 'New Album'}
            </button>
          ) : undefined
        }
      />

      <section className="cu-card" aria-label="Group selection">
        {groupsError && (
          <StatusNotice title="Could not load groups" message={groupsError} tone="warning" />
        )}

        <div className="cu-field" style={{ marginBottom: '0.75rem' }}>
          <label htmlFor={groupSelectId} className="cu-field-hint">
            Select Group
          </label>
          <select
            id={groupSelectId}
            className="cu-input"
            value={groups.some((group) => group.groupId === activeGroupId) ? activeGroupId : ''}
            disabled={isLoadingGroups || groups.length === 0}
            onChange={(event) => {
              const selectedId = event.target.value;
              if (!selectedId) {
                return;
              }
              setGroupInputError(null);
              setActionError(null);
              setGroupInput(selectedId);
              setIsLoading(true);
              setLoadError(null);
              setActiveGroupId(selectedId);
              setSearchParams({ groupId: selectedId });
            }}
          >
            <option value="">
              {isLoadingGroups
                ? 'Loading your groups...'
                : groups.length === 0
                  ? 'No groups available — create one in Groups'
                  : 'Choose a group...'}
            </option>
            {groups.map((group) => (
              <option key={group.groupId} value={group.groupId}>
                {group.name}
              </option>
            ))}
          </select>
        </div>

        <form
          onSubmit={handleSelectGroup}
          style={{
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'flex-end',
            gap: '0.75rem',
          }}
        >
          <div className="cu-field" style={{ flex: '1 1 280px', marginBottom: 0 }}>
            <label htmlFor={groupInputId} className="cu-field-hint">
              Group ID (UUID)
            </label>
            <input
              id={groupInputId}
              type="text"
              className={groupInputError ? 'cu-input cu-input--error' : 'cu-input'}
              value={groupInput}
              onChange={(event) => setGroupInput(event.target.value)}
              placeholder="Optional manual UUID lookup"
            />
          </div>
          <button type="submit" className="cu-btn cu-btn--primary">
            Load Albums
          </button>
        </form>
        {groupInputError && (
          <p className="cu-field-error" role="alert" style={{ marginTop: '0.5rem' }}>
            {groupInputError}
          </p>
        )}
      </section>

      {actionError && (
        <StatusNotice
          title={actionError.title}
          message={actionError.message}
          tone={actionError.tone}
        />
      )}

      {showCreateForm && activeGroupId && (
        <section className="cu-card" aria-label="Create album">
          <h2 className="cu-panel-title" style={{ marginTop: 0 }}>
            Create Album
          </h2>
          <form onSubmit={(event) => void handleCreateAlbum(event)} className="cu-stack">
            <div className="cu-field">
              <label htmlFor={titleInputId} className="cu-field-hint">
                Title (required)
              </label>
              <input
                id={titleInputId}
                type="text"
                className="cu-input"
                maxLength={MAX_ALBUM_TITLE_LENGTH}
                value={title}
                onChange={(event) => setTitle(event.target.value)}
                placeholder="Weekend Trip"
              />
            </div>

            <div className="cu-field">
              <label htmlFor={descInputId} className="cu-field-hint">
                Description (optional)
              </label>
              <input
                id={descInputId}
                type="text"
                className="cu-input"
                maxLength={MAX_ALBUM_DESCRIPTION_LENGTH}
                value={description}
                onChange={(event) => setDescription(event.target.value)}
                placeholder="Photos from our outing"
              />
            </div>

            <div className="cu-field">
              <label htmlFor={visibilityInputId} className="cu-field-hint">
                Visibility
              </label>
              <select
                id={visibilityInputId}
                className="cu-input"
                value={visibility}
                onChange={(event) => setVisibility(event.target.value as AlbumVisibility)}
              >
                <option value="GROUP_MEMBERS">Group Members</option>
                <option value="PRIVATE">Private (Only me &amp; admins)</option>
              </select>
            </div>

            {formError && (
              <p className="cu-field-error" role="alert">
                {formError}
              </p>
            )}

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button
                type="button"
                className="cu-btn cu-btn--ghost"
                onClick={() => setShowCreateForm(false)}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="cu-btn cu-btn--primary"
                disabled={isCreating}
              >
                {isCreating ? 'Creating...' : 'Create Album'}
              </button>
            </div>
          </form>
        </section>
      )}

      {activeGroupId && isLoading && (
        <StatusNotice title="Loading albums" message="Fetching albums for this group..." />
      )}

      {activeGroupId && !isLoading && loadError && (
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
              onClick={() => void fetchAlbums(activeGroupId)}
            >
              Retry
            </button>
          </div>
        </div>
      )}

      {activeGroupId && !isLoading && !loadError && albums.length === 0 && (
        <EmptyState
          icon={<ImageIcon size={22} />}
          title="No albums yet"
          description="Create the first album for this group to start organizing shared photos."
          action={
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              onClick={() => setShowCreateForm(true)}
            >
              New Album
            </button>
          }
        />
      )}

      {activeGroupId && !isLoading && !loadError && albums.length > 0 && (
        <div
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(auto-fill, minmax(280px, 1fr))',
            gap: 'var(--cu-space-4)',
          }}
        >
          {albums.map((album) => (
            <AlbumCard
              key={album.id}
              album={album}
              onSelect={(selected) => navigate(`/media/albums/${selected.id}`)}
              onDelete={(selected) => void handleDeleteAlbum(selected)}
              isDeleting={deletingAlbumId === album.id}
            />
          ))}
        </div>
      )}
    </div>
  );
}
