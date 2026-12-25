import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatEventTimeRange } from '../utils/datetime';

export interface CancelEventTarget {
  id: string;
  title: string;
  startTime: string;
  endTime: string | null;
}

interface CancelEventDialogProps {
  event: CancelEventTarget | null;
  isCancelling: boolean;
  error: string | null;
  onDismiss: () => void;
  onConfirm: () => void;
}

export function CancelEventDialog({
  event,
  isCancelling,
  error,
  onDismiss,
  onConfirm,
}: CancelEventDialogProps) {
  if (!event) {
    return null;
  }

  return (
    <div
      className="cu-events-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="cancel-event-title"
    >
      <div className="cu-events-modal cu-events-modal--narrow">
        <div className="cu-events-modal-header">
          <h2 id="cancel-event-title">Cancel Event</h2>
        </div>

        <p style={{ marginTop: 0 }}>
          Are you sure you want to cancel{' '}
          <strong>{event.title}</strong> ({formatEventTimeRange(event.startTime, event.endTime)})?
          Members will no longer be able to RSVP or update this event.
        </p>

        {error && (
          <StatusNotice
            title="Unable to Cancel Event"
            message={error}
            tone="danger"
          />
        )}

        <div className="cu-events-modal-footer">
          <button
            type="button"
            className="cu-btn"
            onClick={onDismiss}
            disabled={isCancelling}
          >
            Keep Event
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--danger"
            onClick={onConfirm}
            disabled={isCancelling}
          >
            {isCancelling ? 'Cancelling...' : 'Confirm Cancel Event'}
          </button>
        </div>
      </div>
    </div>
  );
}
