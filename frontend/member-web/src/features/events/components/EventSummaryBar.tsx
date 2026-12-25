import type { EventSummaryResponse } from '../types/event';
import { formatEventDateTime, isPastTimestamp } from '../utils/datetime';

interface EventSummaryBarProps {
  events: readonly EventSummaryResponse[];
  hasGroupSelected: boolean;
  onCreateEvent: () => void;
}

export function EventSummaryBar({
  events,
  hasGroupSelected,
  onCreateEvent,
}: EventSummaryBarProps) {
  const scheduledEvents = events.filter((e) => e.status === 'SCHEDULED');
  const upcomingEvents = scheduledEvents.filter(
    (e) => !isPastTimestamp(e.startTime),
  );
  const cancelledCount = events.filter((e) => e.status === 'CANCELLED').length;
  const nextEvent = upcomingEvents[0] ?? null;

  return (
    <section aria-label="Event dashboard summary">
      <div className="cu-events-summary-grid">
        <div className="cu-events-stat-card">
          <div>
            <p className="cu-events-stat-label">Upcoming Scheduled</p>
            <p className="cu-events-stat-value" data-testid="upcoming-events-count">
              {upcomingEvents.length}
            </p>
          </div>
          <p className="cu-events-hint">
            {!hasGroupSelected
              ? 'Select or enter a group ID to load events'
              : nextEvent
                ? `Next: ${nextEvent.title} (${formatEventDateTime(nextEvent.startTime)})`
                : 'No upcoming scheduled events'}
          </p>
        </div>

        <div className="cu-events-stat-card">
          <div>
            <p className="cu-events-stat-label">Group Events</p>
            <p className="cu-events-stat-value" data-testid="total-events-count">
              {events.length}
            </p>
          </div>
          <p className="cu-events-hint">
            {scheduledEvents.length} scheduled · {cancelledCount} cancelled
          </p>
        </div>

        <div className="cu-events-stat-card">
          <div>
            <p className="cu-events-stat-label">Plan Together</p>
            <p className="cu-muted" style={{ margin: '0.25rem 0 0' }}>
              Schedule meetups, set RSVP deadlines, and track group attendance.
            </p>
          </div>
          <div>
            <button
              type="button"
              className="cu-btn cu-btn--primary"
              onClick={onCreateEvent}
            >
              Create Event
            </button>
          </div>
        </div>
      </div>
    </section>
  );
}
