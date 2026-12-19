import { useEffect, useState } from 'react';
import { UsersIcon } from '../../shared/components/Icons';
import { EmptyState } from '../../shared/components/EmptyState';
import { PageHeader } from '../../shared/components/PageHeader';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { groupsApi } from './api/groupsApi';
import { CreateGroupForm } from './components/CreateGroupForm';
import { GroupDetailsPanel } from './components/GroupDetailsPanel';
import { GroupsList } from './components/GroupsList';
import type { CreateGroupRequest, GroupDetails, GroupSummary } from './types';

interface GroupsPageProps {
  /**
   * Identifier of the member whose groups are listed (and who creates new
   * groups). Kept as a prop because Group Service currently trusts the
   * caller-supplied id; once the Auth JWT contract guarantees AuthUser.id is
   * the accepted identity, the registered route can pass useAuth().user?.id.
   */
  memberUserId: string;
}

type ListState = 'loading' | 'ready' | 'error';
type DetailsState = 'idle' | 'loading' | 'ready' | 'error';

/**
 * Groups feature page. Owns the list/details/create state machines; HTTP stays
 * in groupsApi.ts and rendering stays in the three child components.
 */
export function GroupsPage({ memberUserId }: GroupsPageProps) {
  const [summaries, setSummaries] = useState<GroupSummary[] | null>(null);
  const [listState, setListState] = useState<ListState>('loading');
  const [listError, setListError] = useState<string>('');

  const [selectedGroupId, setSelectedGroupId] = useState<string | null>(null);
  const [details, setDetails] = useState<GroupDetails | null>(null);
  const [detailsState, setDetailsState] = useState<DetailsState>('idle');
  const [detailsError, setDetailsError] = useState<string>('');

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string>('');
  const [notice, setNotice] = useState<string>('');

  useEffect(() => {
    let cancelled = false;

    const loadList = async () => {
      try {
        const loaded = await groupsApi.listGroupsForMember(memberUserId);
        if (!cancelled) {
          setSummaries(loaded);
          setListState('ready');
        }
      } catch (error) {
        if (!cancelled) {
          setListError(error instanceof Error ? error.message : 'Unable to load groups.');
          setListState('error');
        }
      }
    };

    void loadList();

    return () => {
      cancelled = true;
    };
  }, [memberUserId]);

  useEffect(() => {
    if (!selectedGroupId) {
      return;
    }
    // Cache check: when the details for exactly this group are already
    // displayed (e.g. straight after creation), skip the redundant fetch.
    if (detailsState === 'ready' && details !== null && details.groupId === selectedGroupId) {
      return;
    }
    let cancelled = false;

    const loadDetails = async () => {
      try {
        const loaded = await groupsApi.getGroupById(selectedGroupId);
        if (!cancelled) {
          setDetails(loaded);
          setDetailsState('ready');
          setDetailsError('');
        }
      } catch (error) {
        if (!cancelled) {
          setDetailsError(error instanceof Error ? error.message : 'Unable to load group details.');
          setDetailsState('error');
        }
      }
    };

    void loadDetails();

    return () => {
      cancelled = true;
    };
  }, [selectedGroupId, details, detailsState]);

  async function refreshList() {
    try {
      const loaded = await groupsApi.listGroupsForMember(memberUserId);
      setSummaries(loaded);
      setListState('ready');
    } catch (error) {
      setListError(error instanceof Error ? error.message : 'Unable to refresh groups.');
      setListState('error');
    }
  }

  async function handleCreate(request: CreateGroupRequest) {
    setCreating(true);
    setCreateError('');
    setNotice('');

    try {
      const created = await groupsApi.createGroup(request);
      setNotice(`Group "${created.name}" was created. You are its owner.`);
      setShowCreateForm(false);
      // The POST response already contains the full details (members included),
      // so display them directly instead of issuing a redundant details GET.
      setDetails(created);
      setDetailsState('ready');
      setDetailsError('');
      setSelectedGroupId(created.groupId);
      await refreshList();
    } catch (error) {
      setCreateError(error instanceof Error ? error.message : 'Unable to create the group.');
    } finally {
      setCreating(false);
    }
  }

  // Derived freshness: while details for the currently selected group load,
  // previously shown details belong to another group and must not display.
  const showDetailsLoading =
    selectedGroupId !== null &&
    (detailsState === 'loading' ||
      detailsState === 'idle' ||
      (details !== null && details.groupId !== selectedGroupId));

  const showDetails =
    selectedGroupId !== null &&
    detailsState === 'ready' &&
    details !== null &&
    details.groupId === selectedGroupId;

  return (
    <div className="cu-stack">
      <PageHeader
        title="My Groups"
        subtitle="Create circles for friends, roommates, and trips, then follow up in one place."
        actions={
          <button
            type="button"
            className="cu-btn cu-btn--primary"
            onClick={() => {
              setNotice('');
              setCreateError('');
              setShowCreateForm(true);
            }}
          >
            New group
          </button>
        }
      />

      {notice ? (
        <div className="cu-notice cu-notice--success" role="status">
          {notice}
        </div>
      ) : null}

      {listState === 'error' ? (
        <StatusNotice title="Groups unavailable" message={listError} tone="danger" />
      ) : null}

      {showCreateForm ? (
        <CreateGroupForm
          createdByUserId={memberUserId}
          creating={creating}
          onCreate={handleCreate}
          onCancel={() => setShowCreateForm(false)}
        />
      ) : null}

      {createError ? (
        <StatusNotice title="Could not create group" message={createError} tone="danger" />
      ) : null}

      {detailsState === 'error' && selectedGroupId !== null ? (
        <StatusNotice title="Group details unavailable" message={detailsError} tone="danger" />
      ) : null}

      {showDetails && details ? (
        <GroupDetailsPanel
          details={details}
          onBack={() => {
            setSelectedGroupId(null);
            setDetailsState('idle');
            setDetails(null);
          }}
        />
      ) : (
        <>
          {listState === 'loading' ? (
            <StatusNotice title="Loading groups" message="Fetching your groups..." />
          ) : null}

          {summaries !== null && summaries.length === 0 && listState === 'ready' ? (
            <EmptyState
              icon={<UsersIcon size={20} />}
              title="No groups yet"
              description="Create your first group to start planning together."
              action={
                <button type="button" className="cu-btn cu-btn--primary" onClick={() => setShowCreateForm(true)}>
                  Create your first group
                </button>
              }
            />
          ) : null}

          {summaries !== null && summaries.length > 0 ? (
            <section aria-label="Groups list">
              <div className="cu-section-header">
                <h2 className="cu-section-title">Your groups</h2>
                <span className="cu-badge">{summaries.length} groups</span>
              </div>
              <GroupsList
                groups={summaries}
                selectedGroupId={selectedGroupId}
                onSelect={(groupId) => {
                  setNotice('');
                  setDetailsState('loading');
                  setSelectedGroupId(groupId);
                }}
              />
            </section>
          ) : null}

          {showDetailsLoading ? (
            <StatusNotice title="Loading group details" message="Fetching members..." />
          ) : null}
        </>
      )}
    </div>
  );
}
