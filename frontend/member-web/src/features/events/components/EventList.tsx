import {
  CalendarIcon,
  MapPinIcon,
  UsersIcon,
} from '../../../shared/components/Icons';
import type { EventStatus, EventSummaryResponse } from '../types/event';
import { formatEventTimeRange, isPastTimestamp } from '../utils/datetime';

export type EventStatusFilter = 'ALL' | EventStatus;

interface EventListProps {
  events: readonly EventSummaryResponse[];
  statusFilter: EventStatusFilter;
  isLoading: boolean;
  hasGroupSelected: boolean;
  canManageGroupEvents: boolean;
  onFilterChange: (filter: EventStatusFilter) => void;
  onView: (eventId: string) => void;
  onEdit: (eventId: string) => void;
  onCancelEvent: (event: EventSummaryResponse) => void;
  onCreateEvent: () => void;
}

export function EventList({
  events,
  statusFilter,
  isLoading,
  hasGroupSelected,
  canManageGroupEvents,
  onFilterChange,
  onView,
  onEdit,
  onCancelEvent,
  onCreateEvent,
}: EventListProps) {
  if (isLoading) {
    return (
      <div className="cu-card" role="status" aria-live="polite">
        <p className="cu-muted" style={{ margin: 0 }}>
          Loading group events...
        </p>
      </div>
    );
  }

  if (!hasGroupSelected) {
    return (
      <div className="cu-card cu-events-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No group selected</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          Select one of your groups or enter a Group UUID above to view, create, and RSVP to events.
        </p>
      </div>
    );
  }

  if (events.length === 0) {
    return (
      <div className="cu-card cu-events-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No events scheduled yet</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          This group does not have any events yet. Create the first event to start collecting RSVPs.
        </p>
        <button
          type="button"
          className="cu-btn cu-btn--primary"
          onClick={onCreateEvent}
        >
          Create Event
        </button>
      </div>
    );
  }

  const filteredEvents =
    statusFilter === 'ALL'
      ? events
      : events.filter((event) => event.status === statusFilter);

  const scheduledCount = events.filter((e) => e.status === 'SCHEDULED').length;
  const cancelledCount = events.filter((e) => e.status === 'CANCELLED').length;

  return (
    <section aria-label="Group events list" className="cu-events-section-stack">
      <div className="cu-events-filter-bar">
        <div className="cu-events-tabs" role="tablist" aria-label="Filter events by status">
          <button
            type="button"
            role="tab"
            aria-selected={statusFilter === 'ALL'}
            className={`cu-events-tab${statusFilter === 'ALL' ? ' cu-events-tab--active' : ''}`}
            onClick={() => onFilterChange('ALL')}
          >
            All ({events.length})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={statusFilter === 'SCHEDULED'}
            className={`cu-events-tab${statusFilter === 'SCHEDULED' ? ' cu-events-tab--active' : ''}`}
            onClick={() => onFilterChange('SCHEDULED')}
          >
            Scheduled ({scheduledCount})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={statusFilter === 'CANCELLED'}
            className={`cu-events-tab${statusFilter === 'CANCELLED' ? ' cu-events-tab--active' : ''}`}
            onClick={() => onFilterChange('CANCELLED')}
          >
            Cancelled ({cancelledCount})
          </button>
        </div>
      </div>

      {filteredEvents.length === 0 ? (
        <div className="cu-card cu-events-empty">
          <h2 style={{ margin: 0, fontSize: '1.0625rem' }}>
            No {statusFilter.toLowerCase()} events
          </h2>
          <p className="cu-muted" style={{ margin: 0 }}>
            Switch the filter above to view other group events.
          </p>
        </div>
      ) : (
        <div className="cu-events-grid">
          {filteredEvents.map((event) => {
            const isCancelled = event.status === 'CANCELLED';
            const isPast = !isCancelled && isPastTimestamp(event.startTime);

            return (
              <article
                key={event.id}
                className={`cu-event-card${isCancelled ? ' cu-event-card--cancelled' : ''}`}
              >
                <div className="cu-events-section-stack" style={{ gap: '0.75rem' }}>
                  <div className="cu-event-card-top">
                    <h3 className="cu-event-card-title">{event.title}</h3>
                    <div style={{ display: 'flex', gap: '0.375rem', flexShrink: 0 }}>
                      {isPast && (
                        <span className="cu-badge cu-badge--warning">PAST</span>
                      )}
                      <span
                        className={`cu-badge ${isCancelled ? 'cu-badge--danger' : 'cu-badge--success'}`}
                      >
                        {event.status}
                      </span>
                    </div>
                  </div>

                  <div className="cu-event-card-meta">
                    <div className="cu-event-meta-row">
                      <CalendarIcon size={15} />
                      <span>{formatEventTimeRange(event.startTime, event.endTime)}</span>
                    </div>
                    <div className="cu-event-meta-row">
                      <MapPinIcon size={15} />
                      <span>{event.location?.trim() || 'Location TBD'}</span>
                    </div>
                    <div className="cu-event-meta-row">
                      <UsersIcon size={15} />
                      <span>
                        {event.maxAttendees !== null
                          ? `Max ${event.maxAttendees} ${event.maxAttendees === 1 ? 'attendee' : 'attendees'}`
                          : 'Unlimited capacity'}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="cu-event-card-actions">
                  <button
                    type="button"
                    className="cu-btn cu-btn--primary cu-btn--sm"
                    onClick={() => onView(event.id)}
                  >
                    View &amp; RSVP
                  </button>
                  {!isCancelled && canManageGroupEvents && (
                    <>
                      <button
                        type="button"
                        className="cu-btn cu-btn--sm"
                        onClick={() => onEdit(event.id)}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="cu-btn cu-btn--sm cu-btn--danger"
                        onClick={() => onCancelEvent(event)}
                      >
                        Cancel Event
                      </button>
                    </>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
