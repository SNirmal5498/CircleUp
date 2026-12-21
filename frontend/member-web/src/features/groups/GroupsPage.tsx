import { useEffect, useState } from 'react';
import { UsersIcon } from '../../shared/components/Icons';
import { EmptyState } from '../../shared/components/EmptyState';
import { PageHeader } from '../../shared/components/PageHeader';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { invitationsApi } from '../invitations/api/invitationsApi';
import { groupsApi } from './api/groupsApi';
import { CreateGroupForm } from './components/CreateGroupForm';
import { EditGroupForm } from './components/EditGroupForm';
import { GroupDetailsPanel } from './components/GroupDetailsPanel';
import { GroupsList } from './components/GroupsList';
import type {
  CreateGroupRequest,
  GroupDetails,
  GroupRole,
  GroupSummary,
  UpdateGroupRequest,
} from './types';

interface GroupsPageProps {
  /**
   * Identifier of the authenticated member. Backend derives authoritative
   * identity from the validated JWT subject.
   */
  memberUserId: string;
}

type ListState = 'loading' | 'ready' | 'error';
type DetailsState = 'idle' | 'loading' | 'ready' | 'error';

/**
 * Groups feature page: owns create, list, details, edit, archive, leave,
 * role management, member removal, and invitation sending workflows.
 */
export function GroupsPage({ memberUserId }: GroupsPageProps) {
  const [summaries, setSummaries] = useState<GroupSummary[] | null>(null);
  const [includeArchived, setIncludeArchived] = useState(false);
  const [listState, setListState] = useState<ListState>('loading');
  const [listError, setListError] = useState<string>('');

  const [selectedGroupId, setSelectedGroupId] = useState<string | null>(null);
  const [details, setDetails] = useState<GroupDetails | null>(null);
  const [detailsState, setDetailsState] = useState<DetailsState>('idle');
  const [detailsError, setDetailsError] = useState<string>('');

  const [showCreateForm, setShowCreateForm] = useState(false);
  const [creating, setCreating] = useState(false);
  const [createError, setCreateError] = useState<string>('');
  const [showEditForm, setShowEditForm] = useState(false);
  const [updating, setUpdating] = useState(false);
  const [updateError, setUpdateError] = useState<string>('');
  const [actionBusy, setActionBusy] = useState(false);
  const [actionError, setActionError] = useState<string>('');
  const [notice, setNotice] = useState<string>('');

  useEffect(() => {
    let cancelled = false;

    const loadList = async () => {
      try {
        const loaded = await groupsApi.listGroupsForMember(memberUserId, includeArchived);
        if (!cancelled) {
          setSummaries(loaded);
          setListState('ready');
          setListError('');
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
  }, [memberUserId, includeArchived]);

  useEffect(() => {
    if (!selectedGroupId) {
      return;
    }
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

  async function refreshList(showArchived = includeArchived) {
    try {
      const loaded = await groupsApi.listGroupsForMember(memberUserId, showArchived);
      setSummaries(loaded);
      setListState('ready');
      setListError('');
    } catch (error) {
      setListError(error instanceof Error ? error.message : 'Unable to refresh groups.');
      setListState('error');
    }
  }

  async function refreshDetails(groupId: string) {
    const loaded = await groupsApi.getGroupById(groupId);
    setDetails(loaded);
    setDetailsState('ready');
    setDetailsError('');
  }

  async function handleCreate(request: CreateGroupRequest) {
    if (creating) {
      return;
    }
    setCreating(true);
    setCreateError('');
    setActionError('');
    setNotice('');

    try {
      const created = await groupsApi.createGroup(request);
      setNotice(`Group "${created.name}" was created. You are its owner.`);
      setShowCreateForm(false);
      setShowEditForm(false);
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

  async function handleUpdate(groupId: string, request: UpdateGroupRequest) {
    if (updating) {
      return;
    }
    setUpdating(true);
    setUpdateError('');
    setActionError('');
    setNotice('');

    try {
      const updated = await groupsApi.updateGroup(groupId, request);
      setDetails(updated);
      setDetailsState('ready');
      setDetailsError('');
      setSelectedGroupId(updated.groupId);
      setShowEditForm(false);
      setNotice(`Group "${updated.name}" was updated.`);
      await refreshList();
    } catch (error) {
      setUpdateError(error instanceof Error ? error.message : 'Unable to update the group.');
    } finally {
      setUpdating(false);
    }
  }

  async function handleArchive(groupId: string) {
    if (actionBusy) {
      return;
    }
    setActionBusy(true);
    setActionError('');
    setNotice('');

    try {
      const archived = await groupsApi.archiveGroup(groupId);
      setDetails(archived);
      setDetailsState('ready');
      setShowEditForm(false);
      setNotice(`Group "${archived.name}" has been archived.`);
      await refreshList();
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to archive the group.');
    } finally {
      setActionBusy(false);
    }
  }

  async function handleLeave(groupId: string) {
    if (actionBusy) {
      return;
    }
    setActionBusy(true);
    setActionError('');
    setNotice('');

    try {
      await groupsApi.leaveGroup(groupId);
      setSelectedGroupId(null);
      setDetails(null);
      setDetailsState('idle');
      setShowEditForm(false);
      setNotice('You have left the group.');
      await refreshList();
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to leave the group.');
    } finally {
      setActionBusy(false);
    }
  }

  async function handleUpdateMemberRole(groupId: string, userId: string, role: GroupRole) {
    if (actionBusy) {
      return;
    }
    setActionBusy(true);
    setActionError('');
    setNotice('');

    try {
      await groupsApi.updateMemberRole(groupId, userId, role);
      await refreshDetails(groupId);
      setNotice(`Member role updated to ${role}.`);
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to update member role.');
    } finally {
      setActionBusy(false);
    }
  }

  async function handleRemoveMember(groupId: string, userId: string) {
    if (actionBusy) {
      return;
    }
    setActionBusy(true);
    setActionError('');
    setNotice('');

    try {
      await groupsApi.removeMember(groupId, userId);
      await refreshDetails(groupId);
      setNotice('Member removed from the group.');
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to remove member.');
    } finally {
      setActionBusy(false);
    }
  }

  async function handleInviteMember(groupId: string, inviteeUserId: string): Promise<boolean> {
    setActionError('');
    setNotice('');
    try {
      await invitationsApi.createInvitation(groupId, { inviteeUserId });
      setNotice('Invitation sent.');
      return true;
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to send invitation.');
      return false;
    }
  }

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
              setUpdateError('');
              setActionError('');
              setShowEditForm(false);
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

      {updateError ? (
        <StatusNotice title="Could not update group" message={updateError} tone="danger" />
      ) : null}

      {actionError ? (
        <StatusNotice title="Action could not be completed" message={actionError} tone="danger" />
      ) : null}

      {detailsState === 'error' && selectedGroupId !== null ? (
        <StatusNotice title="Group details unavailable" message={detailsError} tone="danger" />
      ) : null}

      {showDetails && details ? (
        <>
          {showEditForm ? (
            <EditGroupForm
              group={details}
              updating={updating}
              onUpdate={handleUpdate}
              onCancel={() => {
                setUpdateError('');
                setShowEditForm(false);
              }}
            />
          ) : null}
          <GroupDetailsPanel
            details={details}
            currentUserId={memberUserId}
            busy={actionBusy || updating}
            onBack={() => {
              setShowEditForm(false);
              setUpdateError('');
              setActionError('');
              setSelectedGroupId(null);
              setDetailsState('idle');
              setDetails(null);
            }}
            onEdit={() => {
              setNotice('');
              setUpdateError('');
              setActionError('');
              setShowCreateForm(false);
              setShowEditForm(true);
            }}
            onArchive={() => void handleArchive(details.groupId)}
            onLeave={() => void handleLeave(details.groupId)}
            onUpdateMemberRole={(userId, role) =>
              void handleUpdateMemberRole(details.groupId, userId, role)
            }
            onRemoveMember={(userId) => void handleRemoveMember(details.groupId, userId)}
            onInviteMember={(inviteeUserId) =>
              handleInviteMember(details.groupId, inviteeUserId)
            }
          />
        </>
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
                <button
                  type="button"
                  className="cu-btn cu-btn--primary"
                  onClick={() => setShowCreateForm(true)}
                >
                  Create your first group
                </button>
              }
            />
          ) : null}

          {summaries !== null && summaries.length > 0 ? (
            <section aria-label="Groups list">
              <div className="cu-section-header">
                <h2 className="cu-section-title">Your groups</h2>
                <div className="cu-inv-summary-badges">
                  <label className="cu-group-meta-inline cu-group-filter-toggle">
                    <input
                      type="checkbox"
                      checked={includeArchived}
                      onChange={(event) => {
                        setIncludeArchived(event.target.checked);
                        setListState('loading');
                      }}
                    />
                    <span>Show archived</span>
                  </label>
                  <span className="cu-badge">{summaries.length} groups</span>
                </div>
              </div>
              <GroupsList
                groups={summaries}
                selectedGroupId={selectedGroupId}
                onSelect={(groupId) => {
                  setNotice('');
                  setActionError('');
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
