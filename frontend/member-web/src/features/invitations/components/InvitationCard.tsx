import { CheckCircleIcon, UsersIcon } from '../../../shared/components/Icons';
import type { Invitation } from '../types';

interface InvitationCardProps {
  invitation: Invitation;
  processing: boolean;
  onAccept: (invitationId: string) => void;
  onReject: (invitationId: string) => void;
}

function statusBadgeClass(status: Invitation['status']): string {
  if (status === 'ACCEPTED') {
    return 'cu-badge cu-badge--success';
  }
  if (status === 'DECLINED') {
    return 'cu-badge';
  }
  return 'cu-badge cu-badge--warning';
}

/**
 * One invitation row: group reference, inviter reference, status badge, and
 * accept/reject actions. Actions exist only while the invitation is PENDING,
 * and both buttons are disabled whenever an action for this invitation is in
 * flight so duplicate submissions cannot happen.
 */
export function InvitationCard({
  invitation,
  processing,
  onAccept,
  onReject,
}: InvitationCardProps) {
  const actionsAvailable = invitation.status === 'PENDING';

  return (
    <article className="cu-card cu-card--compact" aria-label={`Invitation ${invitation.invitationId}`}>
      <div className="cu-panel-header">
        <span className="cu-action-title">
          <UsersIcon size={14} /> Group {invitation.groupId}
        </span>
        <span className={statusBadgeClass(invitation.status)}>
          {invitation.status === 'ACCEPTED' ? <CheckCircleIcon size={12} /> : null}
          {invitation.status}
        </span>
      </div>

      <p className="cu-muted">Invited by {invitation.invitedByUserId}</p>

      {actionsAvailable ? (
        <div className="cu-field">
          <button
            type="button"
            className="cu-btn cu-btn--primary cu-btn--sm"
            disabled={processing}
            aria-label={`Accept invitation for group ${invitation.groupId}`}
            onClick={() => onAccept(invitation.invitationId)}
          >
            Accept
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            disabled={processing}
            aria-label={`Reject invitation for group ${invitation.groupId}`}
            onClick={() => onReject(invitation.invitationId)}
          >
            Decline
          </button>
        </div>
      ) : null}
    </article>
  );
}
