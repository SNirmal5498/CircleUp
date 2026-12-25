import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatEventMemberName } from '../api/eventApi';
import type {
  EventMemberOption,
  EventResponse,
  EventRsvpResponse,
  RsvpStatus,
} from '../types/event';
import { formatEventDateTime, formatEventTimeRange } from '../utils/datetime';
import { EventRsvpPanel } from './EventRsvpPanel';

interface EventDetailsModalProps {
  isOpen: boolean;
  isLoading: boolean;
  error: string | null;
  event: EventResponse | null;
  myRsvp: EventRsvpResponse | null;
  rsvps: readonly EventRsvpResponse[];
  isLoadingRsvps: boolean;
  rsvpLoadError: string | null;
  isSubmittingRsvp: boolean;
  rsvpSubmitError: string | null;
  members?: readonly EventMemberOption[];
  currentUserId?: string;
  canManageEvent: boolean;
  onClose: () => void;
  onEdit: (eventId: string) => void;
  onCancelEvent: (event: EventResponse) => void;
  onSubmitRsvp: (status: RsvpStatus) => Promise<void> | void;
}

export function EventDetailsModal({
  isOpen,
  isLoading,
  error,
  event,
  myRsvp,
  rsvps,
  isLoadingRsvps,
  rsvpLoadError,
  isSubmittingRsvp,
  rsvpSubmitError,
  members,
  currentUserId,
  canManageEvent,
  onClose,
  onEdit,
  onCancelEvent,
  onSubmitRsvp,
}: EventDetailsModalProps) {
  if (!isOpen) {
    return null;
  }

  const goingCount = rsvps.filter((item) => item.status === 'GOING').length;
  const isCancelled = event?.status === 'CANCELLED';

  return (
    <div
      className="cu-events-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="event-details-title"
    >
      <div className="cu-events-modal">
        <div className="cu-events-modal-header">
          <div>
            <h2 id="event-details-title">{event?.title ?? 'Event Details'}</h2>
            {event && (
              <div style={{ marginTop: '0.375rem' }}>
                <span
                  className={`cu-badge ${isCancelled ? 'cu-badge--danger' : 'cu-badge--success'}`}
                >
                  {event.status}
                </span>
              </div>
            )}
          </div>
          <button type="button" className="cu-btn cu-btn--sm" onClick={onClose}>
            Close
          </button>
        </div>

        {isLoading && (
          <p className="cu-muted" role="status">
            Loading event details...
          </p>
        )}

        {error && (
          <StatusNotice
            title="Unable to Load Event"
            message={error}
            tone="danger"
          />
        )}

        {!isLoading && !error && event && (
          <>
            <dl className="cu-events-meta-grid">
              <div className="cu-events-meta-item">
                <dt>Schedule</dt>
                <dd>{formatEventTimeRange(event.startTime, event.endTime)}</dd>
              </div>
              <div className="cu-events-meta-item">
                <dt>Location</dt>
                <dd>{event.location?.trim() || 'Location TBD'}</dd>
              </div>
              <div className="cu-events-meta-item">
                <dt>RSVP Deadline</dt>
                <dd>
                  {event.rsvpDeadline
                    ? formatEventDateTime(event.rsvpDeadline)
                    : 'No deadline'}
                </dd>
              </div>
              <div className="cu-events-meta-item">
                <dt>Capacity</dt>
                <dd>
                  {event.maxAttendees !== null
                    ? `${goingCount} / ${event.maxAttendees} going`
                    : 'Unlimited capacity'}
                </dd>
              </div>
              <div className="cu-events-meta-item">
                <dt>Created By</dt>
                <dd title={event.createdByUserId}>
                  {formatEventMemberName(event.createdByUserId, members)}
                </dd>
              </div>
              <div className="cu-events-meta-item">
                <dt>Group ID</dt>
                <dd className="cu-mono">{event.groupId}</dd>
              </div>
            </dl>

            <div className="cu-events-description-box">
              <div
                style={{
                  fontSize: '0.75rem',
                  textTransform: 'uppercase',
                  letterSpacing: '0.03em',
                  fontWeight: 600,
                  marginBottom: '0.25rem',
                }}
                className="cu-muted"
              >
                Description
              </div>
              <div>
                {event.description?.trim() || 'No additional description provided.'}
              </div>
            </div>

            <EventRsvpPanel
              event={event}
              myRsvp={myRsvp}
              rsvps={rsvps}
              isLoading={isLoadingRsvps}
              error={rsvpLoadError}
              isSubmitting={isSubmittingRsvp}
              submitError={rsvpSubmitError}
              members={members}
              currentUserId={currentUserId}
              onSubmitRsvp={onSubmitRsvp}
            />

            <div className="cu-events-modal-footer">
              <button type="button" className="cu-btn" onClick={onClose}>
                Close
              </button>
              {!isCancelled && canManageEvent && (
                <>
                  <button
                    type="button"
                    className="cu-btn cu-btn--danger"
                    onClick={() => onCancelEvent(event)}
                  >
                    Cancel Event
                  </button>
                  <button
                    type="button"
                    className="cu-btn cu-btn--primary"
                    onClick={() => onEdit(event.id)}
                  >
                    Edit Event
                  </button>
                </>
              )}
            </div>
          </>
        )}
      </div>
    </div>
  );
}
