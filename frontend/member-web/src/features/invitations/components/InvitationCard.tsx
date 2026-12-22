import { CalendarIcon, CheckCircleIcon, UsersIcon } from '../../../shared/components/Icons';
import type { Invitation } from '../types';

interface InvitationCardProps {
  invitation: Invitation;
  processing: boolean;
  canCancel?: boolean;
  onAccept: (invitationId: string) => void;
  onReject: (invitationId: string) => void;
  onCancel?: (invitationId: string) => void;
}

function statusBadgeClass(status: Invitation['status']): string {
  if (status === 'ACCEPTED') {
    return 'cu-badge cu-badge--success';
  }
  if (status === 'DECLINED' || status === 'CANCELLED') {
    return 'cu-badge';
  }
  return 'cu-badge cu-badge--warning';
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

/**
 * One received invitation card: group reference, inviter reference, date,
 * status badge, and accept/decline actions. Actions exist only while the
 * invitation is PENDING, and both buttons stay disabled while in flight.
 */
export function InvitationCard({
  invitation,
  processing,
  canCancel = false,
  onAccept,
  onReject,
  onCancel,
}: InvitationCardProps) {
  const actionsAvailable = invitation.status === 'PENDING';
  const createdLabel = formatDate(invitation.createdAt);
  const groupTitle = invitation.groupName?.trim() || 'Group invitation';
  const inviterLabel = invitation.inviterName?.trim() || 'Group administrator';

  return (
    <article
      className="cu-card cu-inv-card"
      aria-label={`Invitation for ${groupTitle}`}
    >
      <div className="cu-inv-card-main">
        <span className="cu-group-avatar" aria-hidden="true">
          <UsersIcon size={18} />
        </span>

        <div className="cu-inv-card-body">
          <div className="cu-inv-card-top">
            <h3 className="cu-inv-card-title">{groupTitle}</h3>
            <span className={statusBadgeClass(invitation.status)}>
              {invitation.status === 'ACCEPTED' ? <CheckCircleIcon size={12} /> : null}
              {invitation.status}
            </span>
          </div>

          <div className="cu-inv-meta">
            <p className="cu-inv-meta-text">
              Invited by {inviterLabel}
            </p>
            {createdLabel ? (
              <span className="cu-group-meta-text cu-group-meta-inline">
                <CalendarIcon size={13} /> {createdLabel}
              </span>
            ) : null}
          </div>
        </div>
      </div>

      {actionsAvailable ? (
        <div className="cu-inv-actions">
          <button
            type="button"
            className="cu-btn cu-btn--primary cu-btn--sm"
            disabled={processing}
            aria-label={`Accept invitation for ${groupTitle}`}
            onClick={() => onAccept(invitation.invitationId)}
          >
            {processing ? 'Updating...' : 'Accept'}
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            disabled={processing}
            aria-label={`Reject invitation for ${groupTitle}`}
            onClick={() => onReject(invitation.invitationId)}
          >
            Decline
          </button>
          {canCancel && onCancel ? (
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              disabled={processing}
              aria-label={`Cancel invitation for ${groupTitle}`}
              onClick={() => onCancel(invitation.invitationId)}
            >
              Cancel
            </button>
          ) : null}
        </div>
      ) : null}
    </article>
  );
}
