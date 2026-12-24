import { useEffect, useRef, useState, type FormEvent } from 'react';
import {
  CalendarIcon,
  CheckCircleIcon,
  FlagIcon,
  MoreVerticalIcon,
  UserIcon,
} from '../../../shared/components/Icons';
import { searchUsers, type UserSearchResult } from '../../profile/api/profileApi';
import { ReportModal } from '../../reports/components/ReportModal';
import type { ReportTargetType } from '../../reports/types/reportTypes';
import type { GroupDetails, GroupRole } from '../types';
import {
  formatMemberDisplayName,
  formatMemberFallback,
  getMemberInitials,
  useMemberProfiles,
} from '../utils/memberProfiles';

const UUID_REGEX =
  /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

interface GroupDetailsPanelProps {
  details: GroupDetails;
  currentUserId?: string;
  busy?: boolean;
  onBack: () => void;
  onEdit?: () => void;
  onArchive?: () => void;
  onLeave?: () => void;
  onUpdateMemberRole?: (userId: string, role: GroupRole) => void;
  onRemoveMember?: (userId: string) => void;
  onInviteMember?: (inviteeUserId: string) => Promise<boolean>;
}

function roleBadgeClass(role: string): string {
  return role === 'OWNER' ? 'cu-badge cu-badge--primary' : 'cu-badge cu-badge--success';
}

function formatDate(iso: string | null): string | null {
  if (!iso) {
    return null;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return null;
  }
  return date.toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  });
}

function getGroupInitial(name: string): string {
  const trimmed = name.trim();
  return trimmed.length > 0 ? trimmed.charAt(0).toUpperCase() : 'G';
}

/**
 * Detail panel for one group: metadata, lifecycle actions (edit, archive, leave),
 * member invitation form, and member list with role/remove actions.
 */
export function GroupDetailsPanel({
  details,
  currentUserId,
  busy = false,
  onBack,
  onEdit,
  onArchive,
  onLeave,
  onUpdateMemberRole,
  onRemoveMember,
  onInviteMember,
}: GroupDetailsPanelProps) {
  const [confirmArchive, setConfirmArchive] = useState(false);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchResults, setSearchResults] = useState<UserSearchResult[]>([]);
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState('');
  const [searchAttempted, setSearchAttempted] = useState(false);
  const [selectedUser, setSelectedUser] = useState<UserSearchResult | null>(null);
  const [inviteError, setInviteError] = useState('');
  const [inviting, setInviting] = useState(false);
  const [actionsMenuOpen, setActionsMenuOpen] = useState(false);
  const actionsMenuRef = useRef<HTMLDivElement | null>(null);
  const [reportTarget, setReportTarget] = useState<{
    targetType: ReportTargetType;
    targetId: string;
    targetLabel: string;
  } | null>(null);

  useEffect(() => {
    if (!actionsMenuOpen) {
      return;
    }
    function handleOutsideClick(event: MouseEvent) {
      if (actionsMenuRef.current && !actionsMenuRef.current.contains(event.target as Node)) {
        setActionsMenuOpen(false);
      }
    }
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setActionsMenuOpen(false);
      }
    }
    document.addEventListener('mousedown', handleOutsideClick);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleOutsideClick);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [actionsMenuOpen]);

  const createdLabel = formatDate(details.createdAt);
  const memberCountLabel =
    details.members.length === 1 ? '1 member' : `${details.members.length} members`;
  const isArchived = details.status === 'ARCHIVED';
  const currentMembership = currentUserId
    ? details.members.find((m) => m.userId === currentUserId)
    : undefined;
  const isOwner = currentMembership?.role === 'OWNER';
  const isMember = Boolean(currentMembership);

  const memberIds = details.members.map((member) => member.userId);
  const { profiles, loading: profilesLoading } = useMemberProfiles(memberIds);

  useEffect(() => {
    const trimmed = searchQuery.trim();
    if (!isOwner || isArchived || selectedUser || trimmed.length < 2) {
      return;
    }

    let cancelled = false;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      setSearching(true);
      setSearchError('');
      searchUsers(trimmed, 10, controller.signal)
        .then((results) => {
          if (!cancelled) {
            setSearchResults(Array.isArray(results) ? results : []);
            setSearchAttempted(true);
          }
        })
        .catch((error: unknown) => {
          if (!cancelled && !controller.signal.aborted) {
            setSearchResults([]);
            setSearchAttempted(true);
            setSearchError(
              error instanceof Error && error.message
                ? error.message
                : 'Unable to search users right now.',
            );
          }
        })
        .finally(() => {
          if (!cancelled) {
            setSearching(false);
          }
        });
    }, 300);

    return () => {
      cancelled = true;
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [searchQuery, selectedUser, isOwner, isArchived]);

  async function handleInviteSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!onInviteMember || inviting || busy) {
      return;
    }

    if (!selectedUser) {
      setInviteError('Please search for and select a user to invite.');
      return;
    }

    if (!UUID_REGEX.test(selectedUser.userId)) {
      setInviteError('Selected user does not have a valid identifier.');
      return;
    }

    setInviteError('');
    setInviting(true);
    try {
      const succeeded = await onInviteMember(selectedUser.userId);
      if (succeeded) {
        setSelectedUser(null);
        setSearchQuery('');
        setSearchResults([]);
        setSearchAttempted(false);
        setSearchError('');
      }
    } finally {
      setInviting(false);
    }
  }

  return (
    <section
      className="cu-card cu-group-detail"
      aria-label={`Details for group ${details.name}`}
    >
      <div className="cu-group-detail-head">
        <div className="cu-group-detail-identity">
          <span className="cu-group-avatar cu-group-avatar--lg" aria-hidden="true">
            {getGroupInitial(details.name)}
          </span>
          <div className="cu-group-card-title-wrap">
            <div className="cu-inv-card-top">
              <h2 className="cu-group-detail-title">{details.name}</h2>
              {isArchived ? <span className="cu-badge cu-badge--warning">ARCHIVED</span> : null}
            </div>
            {createdLabel ? (
              <span className="cu-group-meta-text cu-group-meta-inline">
                <CalendarIcon size={13} /> Created {createdLabel}
              </span>
            ) : null}
          </div>
        </div>

        <div className="cu-group-form-actions">
          {!isArchived && isOwner && onEdit ? (
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              disabled={busy}
              onClick={onEdit}
            >
              Edit group
            </button>
          ) : null}
          {!isArchived && !isOwner && onEdit && !currentUserId ? (
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              disabled={busy}
              onClick={onEdit}
            >
              Edit group
            </button>
          ) : null}
          {!isArchived && isOwner && onArchive ? (
            confirmArchive ? (
              <>
                <button
                  type="button"
                  className="cu-btn cu-btn--sm cu-btn--danger"
                  disabled={busy}
                  onClick={() => {
                    setConfirmArchive(false);
                    onArchive();
                  }}
                >
                  Confirm archive
                </button>
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  disabled={busy}
                  onClick={() => setConfirmArchive(false)}
                >
                  Cancel
                </button>
              </>
            ) : (
              <button
                type="button"
                className="cu-btn cu-btn--ghost cu-btn--sm"
                disabled={busy}
                onClick={() => setConfirmArchive(true)}
              >
                Archive group
              </button>
            )
          ) : null}
          {!isArchived && isMember && onLeave ? (
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              disabled={busy}
              onClick={onLeave}
            >
              Leave group
            </button>
          ) : null}
          <button type="button" className="cu-btn cu-btn--sm" onClick={onBack}>
            Back to my groups
          </button>
          <div ref={actionsMenuRef} style={{ position: 'relative' }}>
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              aria-label="More group actions"
              aria-haspopup="menu"
              aria-expanded={actionsMenuOpen}
              onClick={() => setActionsMenuOpen((open) => !open)}
            >
              <MoreVerticalIcon size={16} />
            </button>
            {actionsMenuOpen ? (
              <div
                role="menu"
                aria-label="Group actions menu"
                className="cu-card"
                style={{
                  position: 'absolute',
                  right: 0,
                  top: 'calc(100% + 6px)',
                  minWidth: '170px',
                  padding: '6px',
                  zIndex: 40,
                  boxShadow: '0 10px 24px rgba(0, 0, 0, 0.25)',
                }}
              >
                <button
                  type="button"
                  role="menuitem"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  style={{
                    width: '100%',
                    justifyContent: 'flex-start',
                    gap: '8px',
                  }}
                  onClick={() => {
                    setActionsMenuOpen(false);
                    setReportTarget({
                      targetType: 'GROUP',
                      targetId: details.groupId,
                      targetLabel: details.name,
                    });
                  }}
                >
                  <FlagIcon size={14} />
                  Report Group
                </button>
              </div>
            ) : null}
          </div>
        </div>
      </div>

      {isArchived ? (
        <div className="cu-notice cu-notice--warning" role="status">
          This group is archived. It is read-only and no new edits, invitations, or membership changes are allowed.
        </div>
      ) : null}

      <p className="cu-group-detail-desc">
        {details.description && details.description.length > 0
          ? details.description
          : 'No description yet.'}
      </p>

      {!isArchived && isOwner && onInviteMember ? (
        <>
          <div className="cu-group-detail-divider" />
          <form
            className="cu-form"
            aria-label="Invite member"
            onSubmit={(event) => void handleInviteSubmit(event)}
            noValidate
          >
            <div className="cu-section-header">
              <h3 className="cu-section-title">Invite a member</h3>
            </div>
            {selectedUser ? (
              <div className="cu-member-invite-row" role="status" aria-label="Selected invitee">
                <div className="cu-member-info" style={{ flex: 1 }}>
                  <span className="cu-member-avatar" aria-hidden="true">
                    <span className="cu-member-initials">
                      {getMemberInitials(selectedUser.fullName, selectedUser.email) || 'U'}
                    </span>
                  </span>
                  <div className="cu-member-meta">
                    <span className="cu-member-name">{selectedUser.fullName || selectedUser.email}</span>
                    <span className="cu-member-email">{selectedUser.email}</span>
                  </div>
                </div>
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  disabled={inviting || busy}
                  onClick={() => {
                    setSelectedUser(null);
                    setInviteError('');
                  }}
                >
                  Change
                </button>
                <button
                  type="submit"
                  className="cu-btn cu-btn--primary cu-btn--sm"
                  disabled={inviting || busy}
                >
                  {inviting ? 'Sending...' : 'Send invitation'}
                </button>
              </div>
            ) : (
              <>
                <div className="cu-member-invite-row">
                  <input
                    id="invitee-user-search"
                    aria-label="Search by name or email"
                    className={inviteError ? 'cu-input cu-input--error' : 'cu-input'}
                    placeholder="Search by name or email"
                    value={searchQuery}
                    disabled={inviting || busy}
                    onChange={(event) => {
                      const val = event.target.value;
                      setSearchQuery(val);
                      if (val.trim().length < 2) {
                        setSearchResults([]);
                        setSearchAttempted(false);
                        setSearchError('');
                      }
                      if (inviteError) {
                        setInviteError('');
                      }
                    }}
                  />
                  <button
                    type="submit"
                    className="cu-btn cu-btn--primary cu-btn--sm"
                    disabled={inviting || busy || !selectedUser}
                  >
                    {inviting ? 'Sending...' : 'Send invitation'}
                  </button>
                </div>

                {searching ? (
                  <span className="cu-muted" style={{ fontSize: '0.85rem' }}>
                    Searching users...
                  </span>
                ) : null}

                {searchError ? (
                  <span className="cu-field-error" role="alert">
                    {searchError}
                  </span>
                ) : null}

                {!searching && !searchError && searchAttempted && searchResults.length === 0 ? (
                  <span className="cu-muted" style={{ fontSize: '0.85rem' }}>
                    No matching users found.
                  </span>
                ) : null}

                {searchResults.length > 0 ? (
                  <ul className="cu-member-list" aria-label="User search results">
                    {searchResults.map((candidate) => {
                      const alreadyMember = details.members.some(
                        (member) => member.userId === candidate.userId,
                      );
                      const initials = getMemberInitials(candidate.fullName, candidate.email);
                      return (
                        <li key={candidate.userId} className="cu-member-row">
                          <div className="cu-member-info">
                            <span className="cu-member-avatar" aria-hidden="true">
                              {initials ? (
                                <span className="cu-member-initials">{initials}</span>
                              ) : (
                                <UserIcon size={15} />
                              )}
                            </span>
                            <div className="cu-member-meta">
                              <span className="cu-member-name">
                                {candidate.fullName || candidate.email}
                              </span>
                              <span className="cu-member-email">{candidate.email}</span>
                            </div>
                          </div>
                          {alreadyMember ? (
                            <span className="cu-badge">Already member</span>
                          ) : (
                            <button
                              type="button"
                              className="cu-btn cu-btn--sm"
                              onClick={() => {
                                setSelectedUser(candidate);
                                setSearchResults([]);
                                setSearchAttempted(false);
                                setInviteError('');
                              }}
                            >
                              Select
                            </button>
                          )}
                        </li>
                      );
                    })}
                  </ul>
                ) : null}
              </>
            )}
            {inviteError ? (
              <span className="cu-field-error" role="alert">
                {inviteError}
              </span>
            ) : null}
          </form>
        </>
      ) : null}

      <div className="cu-group-detail-divider" />

      <div className="cu-section-header">
        <h3 className="cu-section-title">Members</h3>
        <span className="cu-badge">{memberCountLabel}</span>
      </div>

      <ul className="cu-member-list" aria-label="Group members">
        {details.members.map((member) => {
          const memberSinceLabel = formatDate(member.memberSince);
          const isMemberOwner = member.role === 'OWNER';
          const nextRole: GroupRole = isMemberOwner ? 'MEMBER' : 'OWNER';
          const profile = profiles[member.userId] ?? null;
          const fullName = profile?.fullName?.trim() || '';
          const email = profile?.email?.trim() || '';
          const displayName = formatMemberDisplayName(member.userId, profiles);
          const initials = getMemberInitials(fullName, email);

          return (
            <li
              key={`${details.groupId}-${member.userId}`}
              className="cu-member-row"
            >
              <div className="cu-member-info">
                <span
                  className={isMemberOwner ? 'cu-member-avatar cu-member-avatar--owner' : 'cu-member-avatar'}
                  aria-hidden="true"
                >
                  {initials ? (
                    <span className="cu-member-initials">{initials}</span>
                  ) : (
                    <UserIcon size={15} />
                  )}
                </span>
                <div className="cu-member-meta">
                  <span
                    className="cu-member-name"
                    title={profile ? undefined : member.userId}
                  >
                    {profilesLoading && !profile ? formatMemberFallback(member.userId) : displayName}
                  </span>
                  <div className="cu-member-secondary">
                    {email ? <span className="cu-member-email">{email}</span> : null}
                    {memberSinceLabel ? (
                      <span className="cu-group-meta-text">
                        {email ? '· ' : ''}Joined {memberSinceLabel}
                      </span>
                    ) : null}
                  </div>
                </div>
              </div>

              <div className="cu-member-row-actions">
                <span className={roleBadgeClass(member.role)}>
                  {isMemberOwner ? <CheckCircleIcon size={12} /> : null}
                  {member.role}
                </span>
                {!isArchived && isOwner && onUpdateMemberRole ? (
                  <button
                    type="button"
                    className="cu-btn cu-btn--ghost cu-btn--sm"
                    disabled={busy}
                    aria-label={`Change role for ${displayName} to ${nextRole}`}
                    onClick={() => onUpdateMemberRole(member.userId, nextRole)}
                  >
                    {isMemberOwner ? 'Make member' : 'Make owner'}
                  </button>
                ) : null}
                {!isArchived && isOwner && onRemoveMember ? (
                  <button
                    type="button"
                    className="cu-btn cu-btn--ghost cu-btn--sm"
                    disabled={busy}
                    aria-label={`Remove ${displayName} from group`}
                    onClick={() => onRemoveMember(member.userId)}
                  >
                    Remove
                  </button>
                ) : null}
                {currentUserId && member.userId !== currentUserId ? (
                  <button
                    type="button"
                    className="cu-btn cu-btn--ghost cu-btn--sm"
                    disabled={busy}
                    aria-label={`Report ${displayName}`}
                    onClick={() =>
                      setReportTarget({
                        targetType: 'USER',
                        targetId: member.userId,
                        targetLabel: displayName,
                      })
                    }
                  >
                    <FlagIcon size={13} />
                    Report User
                  </button>
                ) : null}
              </div>
            </li>
          );
        })}
      </ul>

      {reportTarget ? (
        <ReportModal
          targetType={reportTarget.targetType}
          targetId={reportTarget.targetId}
          targetLabel={reportTarget.targetLabel}
          onClose={() => setReportTarget(null)}
        />
      ) : null}
    </section>
  );
}
