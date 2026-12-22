import { useState, type FormEvent } from 'react';
import { CalendarIcon, CheckCircleIcon, UserIcon } from '../../../shared/components/Icons';
import type { GroupDetails, GroupRole } from '../types';
import {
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
  const [inviteeInput, setInviteeInput] = useState('');
  const [inviteError, setInviteError] = useState('');
  const [inviting, setInviting] = useState(false);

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

  async function handleInviteSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!onInviteMember || inviting || busy) {
      return;
    }

    const trimmed = inviteeInput.trim();
    if (trimmed.length === 0) {
      setInviteError('Invitee user ID (UUID) is required.');
      return;
    }
    if (!UUID_REGEX.test(trimmed)) {
      setInviteError('Invitee user ID must be a valid UUID.');
      return;
    }

    setInviteError('');
    setInviting(true);
    try {
      const succeeded = await onInviteMember(trimmed);
      if (succeeded) {
        setInviteeInput('');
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
            <div className="cu-member-invite-row">
              <input
                id="invitee-user-id"
                aria-label="Invitee user ID"
                className={inviteError ? 'cu-input cu-input--error' : 'cu-input'}
                placeholder="Enter user UUID to invite"
                value={inviteeInput}
                disabled={inviting || busy}
                onChange={(event) => {
                  setInviteeInput(event.target.value);
                  if (inviteError) {
                    setInviteError('');
                  }
                }}
              />
              <button
                type="submit"
                className="cu-btn cu-btn--primary cu-btn--sm"
                disabled={inviting || busy}
              >
                {inviting ? 'Sending...' : 'Send invitation'}
              </button>
            </div>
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
          const displayName = fullName || formatMemberFallback(member.userId);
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
              </div>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
