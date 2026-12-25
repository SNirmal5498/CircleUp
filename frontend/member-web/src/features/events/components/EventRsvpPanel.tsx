import { useState } from 'react';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatEventMemberName } from '../api/eventApi';
import {
  RSVP_STATUSES,
  type EventMemberOption,
  type EventResponse,
  type EventRsvpResponse,
  type RsvpStatus,
} from '../types/event';
import { formatEventDateTime, isPastTimestamp } from '../utils/datetime';

interface EventRsvpPanelProps {
  event: EventResponse;
  myRsvp: EventRsvpResponse | null;
  rsvps: readonly EventRsvpResponse[];
  isLoading: boolean;
  error: string | null;
  isSubmitting: boolean;
  submitError: string | null;
  members?: readonly EventMemberOption[];
  currentUserId?: string;
  onSubmitRsvp: (status: RsvpStatus) => Promise<void> | void;
}

type RsvpFilter = 'ALL' | RsvpStatus;

const RSVP_LABELS: Record<RsvpStatus, string> = {
  GOING: 'Going',
  MAYBE: 'Maybe',
  NOT_GOING: 'Not Going',
};

function rsvpBadgeClass(status: RsvpStatus): string {
  switch (status) {
    case 'GOING':
      return 'cu-badge cu-badge--success';
    case 'MAYBE':
      return 'cu-badge cu-badge--warning';
    case 'NOT_GOING':
      return 'cu-badge';
  }
}

function rsvpChoiceClass(status: RsvpStatus, isActive: boolean): string {
  if (!isActive) {
    return 'cu-rsvp-choice';
  }
  switch (status) {
    case 'GOING':
      return 'cu-rsvp-choice cu-rsvp-choice--going';
    case 'MAYBE':
      return 'cu-rsvp-choice cu-rsvp-choice--maybe';
    case 'NOT_GOING':
      return 'cu-rsvp-choice cu-rsvp-choice--not-going';
  }
}

export function EventRsvpPanel({
  event,
  myRsvp,
  rsvps,
  isLoading,
  error,
  isSubmitting,
  submitError,
  members,
  currentUserId,
  onSubmitRsvp,
}: EventRsvpPanelProps) {
  const [statusFilter, setStatusFilter] = useState<RsvpFilter>('ALL');

  const isCancelled = event.status === 'CANCELLED';
  const hasStarted = isPastTimestamp(event.startTime);
  const deadlinePassed = isPastTimestamp(event.rsvpDeadline);
  const isRsvpClosed = isCancelled || hasStarted || deadlinePassed;

  const closedReason = isCancelled
    ? 'RSVPs are closed because this event has been cancelled.'
    : hasStarted
      ? 'RSVPs are closed because this event has already started.'
      : deadlinePassed
        ? 'The RSVP deadline for this event has passed.'
        : null;

  const goingRsvps = rsvps.filter((item) => item.status === 'GOING');
  const maybeRsvps = rsvps.filter((item) => item.status === 'MAYBE');
  const notGoingRsvps = rsvps.filter((item) => item.status === 'NOT_GOING');

  const isAtCapacity =
    event.maxAttendees !== null && goingRsvps.length >= event.maxAttendees;

  const filteredRsvps =
    statusFilter === 'ALL'
      ? rsvps
      : rsvps.filter((item) => item.status === statusFilter);

  return (
    <section className="cu-rsvp-section" aria-label="Event RSVPs">
      <div>
        <h3 style={{ margin: '0 0 0.25rem', fontSize: '1rem' }}>Your RSVP</h3>
        <p className="cu-events-hint">
          {myRsvp
            ? `Current response: ${RSVP_LABELS[myRsvp.status]} (updated ${formatEventDateTime(myRsvp.updatedAt)})`
            : 'You have not responded to this event yet.'}
        </p>
      </div>

      {closedReason && (
        <StatusNotice title="RSVPs Closed" message={closedReason} tone="warning" />
      )}

      {!isRsvpClosed && isAtCapacity && myRsvp?.status !== 'GOING' && (
        <StatusNotice
          title="Event at Maximum Capacity"
          message={`All ${event.maxAttendees} confirmed spots are currently filled. You can still select Maybe or Not Going.`}
          tone="warning"
        />
      )}

      {submitError && (
        <StatusNotice
          title="Unable to Submit RSVP"
          message={submitError}
          tone="danger"
        />
      )}

      <div className="cu-rsvp-controls" role="group" aria-label="Choose your RSVP status">
        {RSVP_STATUSES.map((status) => {
          const isActive = myRsvp?.status === status;
          return (
            <button
              key={status}
              type="button"
              className={rsvpChoiceClass(status, isActive)}
              aria-pressed={isActive}
              disabled={isRsvpClosed || isSubmitting}
              onClick={() => {
                void onSubmitRsvp(status);
              }}
            >
              {isSubmitting ? 'Saving...' : RSVP_LABELS[status]}
            </button>
          );
        })}
      </div>

      <div className="cu-events-section-stack" style={{ gap: '0.75rem' }}>
        <div
          style={{
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'center',
            justifyContent: 'space-between',
            gap: '0.5rem',
          }}
        >
          <h3 style={{ margin: 0, fontSize: '1rem' }}>
            Participant Responses ({rsvps.length})
          </h3>
          <div className="cu-rsvp-counts">
            <span className="cu-badge cu-badge--success">
              Going: {goingRsvps.length}
              {event.maxAttendees !== null ? ` / ${event.maxAttendees}` : ''}
            </span>
            <span className="cu-badge cu-badge--warning">
              Maybe: {maybeRsvps.length}
            </span>
            <span className="cu-badge">
              Not Going: {notGoingRsvps.length}
            </span>
          </div>
        </div>

        <div className="cu-events-tabs" role="tablist" aria-label="Filter RSVP participants">
          <button
            type="button"
            role="tab"
            aria-selected={statusFilter === 'ALL'}
            className={`cu-events-tab${statusFilter === 'ALL' ? ' cu-events-tab--active' : ''}`}
            onClick={() => setStatusFilter('ALL')}
          >
            All ({rsvps.length})
          </button>
          {RSVP_STATUSES.map((status) => {
            const count =
              status === 'GOING'
                ? goingRsvps.length
                : status === 'MAYBE'
                  ? maybeRsvps.length
                  : notGoingRsvps.length;
            return (
              <button
                key={status}
                type="button"
                role="tab"
                aria-selected={statusFilter === status}
                className={`cu-events-tab${statusFilter === status ? ' cu-events-tab--active' : ''}`}
                onClick={() => setStatusFilter(status)}
              >
                {RSVP_LABELS[status]} ({count})
              </button>
            );
          })}
        </div>

        {isLoading && (
          <p className="cu-muted" role="status">
            Loading RSVP responses...
          </p>
        )}

        {error && (
          <StatusNotice
            title="Unable to Load RSVPs"
            message={error}
            tone="danger"
          />
        )}

        {!isLoading && !error && filteredRsvps.length === 0 && (
          <p className="cu-muted" style={{ margin: 0 }}>
            {rsvps.length === 0
              ? 'No RSVPs have been submitted yet.'
              : `No participants marked "${RSVP_LABELS[statusFilter as RsvpStatus]}".`}
          </p>
        )}

        {!isLoading && !error && filteredRsvps.length > 0 && (
          <ul className="cu-rsvp-list" aria-label="RSVP participants list">
            {filteredRsvps.map((rsvp) => {
              const isCurrentUser =
                Boolean(currentUserId) &&
                rsvp.userId.toLowerCase() === currentUserId!.toLowerCase();

              return (
                <li key={rsvp.id} className="cu-rsvp-row">
                  <div className="cu-rsvp-user">
                    <strong title={rsvp.userId}>
                      {formatEventMemberName(rsvp.userId, members)}
                    </strong>
                    {isCurrentUser && (
                      <span className="cu-badge cu-badge--primary">You</span>
                    )}
                    <span className="cu-events-hint">
                      Updated {formatEventDateTime(rsvp.updatedAt)}
                    </span>
                  </div>
                  <span className={rsvpBadgeClass(rsvp.status)}>
                    {RSVP_LABELS[rsvp.status]}
                  </span>
                </li>
              );
            })}
          </ul>
        )}
      </div>
    </section>
  );
}
