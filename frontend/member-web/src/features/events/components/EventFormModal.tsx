import { useState, type FormEvent } from 'react';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import type {
  CreateEventRequest,
  EventResponse,
  UpdateEventRequest,
} from '../types/event';
import { formatIsoToLocalDateTimeInput } from '../utils/datetime';
import {
  validateEventForm,
  type EventFormErrors,
  type EventFormValues,
} from '../utils/validation';

interface EventFormModalProps {
  isOpen: boolean;
  mode: 'create' | 'edit';
  initialGroupId: string;
  initialEvent: EventResponse | null;
  isLoadingInitial: boolean;
  loadError: string | null;
  submitError: string | null;
  isSubmitting: boolean;
  onClose: () => void;
  onCreate: (payload: CreateEventRequest) => Promise<void> | void;
  onUpdate: (eventId: string, payload: UpdateEventRequest) => Promise<void> | void;
}

function buildInitialValues(
  mode: 'create' | 'edit',
  initialGroupId: string,
  initialEvent: EventResponse | null,
): EventFormValues {
  if (mode === 'edit' && initialEvent) {
    return {
      groupId: initialEvent.groupId,
      title: initialEvent.title,
      description: initialEvent.description ?? '',
      location: initialEvent.location ?? '',
      startTime: formatIsoToLocalDateTimeInput(initialEvent.startTime),
      endTime: formatIsoToLocalDateTimeInput(initialEvent.endTime),
      rsvpDeadline: formatIsoToLocalDateTimeInput(initialEvent.rsvpDeadline),
      maxAttendees:
        initialEvent.maxAttendees !== null
          ? String(initialEvent.maxAttendees)
          : '',
    };
  }

  return {
    groupId: initialGroupId,
    title: '',
    description: '',
    location: '',
    startTime: '',
    endTime: '',
    rsvpDeadline: '',
    maxAttendees: '',
  };
}

interface EventFormBodyProps {
  mode: 'create' | 'edit';
  initialValues: EventFormValues;
  initialEventId?: string;
  isCancelledEvent: boolean;
  hasFixedGroupId: boolean;
  submitError: string | null;
  isSubmitting: boolean;
  onClose: () => void;
  onCreate: (payload: CreateEventRequest) => Promise<void> | void;
  onUpdate: (eventId: string, payload: UpdateEventRequest) => Promise<void> | void;
}

function EventFormBody({
  mode,
  initialValues,
  initialEventId,
  isCancelledEvent,
  hasFixedGroupId,
  submitError,
  isSubmitting,
  onClose,
  onCreate,
  onUpdate,
}: EventFormBodyProps) {
  const [values, setValues] = useState<EventFormValues>(initialValues);
  const [errors, setErrors] = useState<EventFormErrors>({});

  function handleFieldChange<K extends keyof EventFormValues>(
    field: K,
    nextValue: EventFormValues[K],
  ) {
    setValues((prev) => ({ ...prev, [field]: nextValue }));
    if (errors[field]) {
      setErrors((prev) => ({ ...prev, [field]: undefined }));
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isCancelledEvent || isSubmitting) {
      return;
    }

    const result = validateEventForm(values, { mode });
    if (!result.isValid) {
      setErrors(result.errors);
      return;
    }

    setErrors({});
    if (mode === 'edit' && initialEventId) {
      void onUpdate(initialEventId, result.updatePayload);
    } else {
      void onCreate(result.createPayload);
    }
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      {isCancelledEvent && (
        <div style={{ marginBottom: '1rem' }}>
          <StatusNotice
            title="Event Cancelled"
            message="A cancelled event cannot be updated."
            tone="warning"
          />
        </div>
      )}

      {submitError && (
        <div style={{ marginBottom: '1rem' }}>
          <StatusNotice
            title={mode === 'edit' ? 'Unable to Update Event' : 'Unable to Create Event'}
            message={submitError}
            tone="danger"
          />
        </div>
      )}

      <div className="cu-events-form-grid">
        <div className="cu-events-field cu-events-form-full">
          <label className="cu-events-label" htmlFor="event-group-id">
            Group ID (UUID)
            {mode === 'create' && <span className="cu-events-required">*</span>}
          </label>
          <input
            id="event-group-id"
            type="text"
            className={`cu-events-input cu-mono${errors.groupId ? ' cu-events-input--error' : ''}`}
            value={values.groupId}
            disabled={mode === 'edit' || hasFixedGroupId || isSubmitting}
            onChange={(e) => handleFieldChange('groupId', e.target.value)}
            placeholder="e.g. 11111111-1111-4111-8111-111111111111"
          />
          {errors.groupId && (
            <p className="cu-events-error-text" role="alert">
              {errors.groupId}
            </p>
          )}
        </div>

        <div className="cu-events-field cu-events-form-full">
          <label className="cu-events-label" htmlFor="event-title">
            Event Title
            <span className="cu-events-required">*</span>
          </label>
          <input
            id="event-title"
            type="text"
            maxLength={255}
            className={`cu-events-input${errors.title ? ' cu-events-input--error' : ''}`}
            value={values.title}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('title', e.target.value)}
            placeholder="e.g. Weekend Game Night"
          />
          {errors.title && (
            <p className="cu-events-error-text" role="alert">
              {errors.title}
            </p>
          )}
        </div>

        <div className="cu-events-field">
          <label className="cu-events-label" htmlFor="event-start-time">
            Start Date &amp; Time
            <span className="cu-events-required">*</span>
          </label>
          <input
            id="event-start-time"
            type="datetime-local"
            className={`cu-events-input${errors.startTime ? ' cu-events-input--error' : ''}`}
            value={values.startTime}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('startTime', e.target.value)}
          />
          {errors.startTime && (
            <p className="cu-events-error-text" role="alert">
              {errors.startTime}
            </p>
          )}
        </div>

        <div className="cu-events-field">
          <label className="cu-events-label" htmlFor="event-end-time">
            End Date &amp; Time
          </label>
          <input
            id="event-end-time"
            type="datetime-local"
            className={`cu-events-input${errors.endTime ? ' cu-events-input--error' : ''}`}
            value={values.endTime}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('endTime', e.target.value)}
          />
          {errors.endTime && (
            <p className="cu-events-error-text" role="alert">
              {errors.endTime}
            </p>
          )}
        </div>

        <div className="cu-events-field">
          <label className="cu-events-label" htmlFor="event-rsvp-deadline">
            RSVP Deadline
          </label>
          <input
            id="event-rsvp-deadline"
            type="datetime-local"
            className={`cu-events-input${errors.rsvpDeadline ? ' cu-events-input--error' : ''}`}
            value={values.rsvpDeadline}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('rsvpDeadline', e.target.value)}
          />
          {errors.rsvpDeadline && (
            <p className="cu-events-error-text" role="alert">
              {errors.rsvpDeadline}
            </p>
          )}
        </div>

        <div className="cu-events-field">
          <label className="cu-events-label" htmlFor="event-max-attendees">
            Maximum Attendees
          </label>
          <input
            id="event-max-attendees"
            type="number"
            min={1}
            step={1}
            className={`cu-events-input${errors.maxAttendees ? ' cu-events-input--error' : ''}`}
            value={values.maxAttendees}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('maxAttendees', e.target.value)}
            placeholder="Leave empty for unlimited"
          />
          {errors.maxAttendees && (
            <p className="cu-events-error-text" role="alert">
              {errors.maxAttendees}
            </p>
          )}
        </div>

        <div className="cu-events-field cu-events-form-full">
          <label className="cu-events-label" htmlFor="event-location">
            Location
          </label>
          <input
            id="event-location"
            type="text"
            maxLength={500}
            className={`cu-events-input${errors.location ? ' cu-events-input--error' : ''}`}
            value={values.location}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('location', e.target.value)}
            placeholder="e.g. Community Clubhouse or Video Link"
          />
          {errors.location && (
            <p className="cu-events-error-text" role="alert">
              {errors.location}
            </p>
          )}
        </div>

        <div className="cu-events-field cu-events-form-full">
          <label className="cu-events-label" htmlFor="event-description">
            Description
          </label>
          <textarea
            id="event-description"
            className="cu-events-textarea"
            value={values.description}
            disabled={isCancelledEvent || isSubmitting}
            onChange={(e) => handleFieldChange('description', e.target.value)}
            placeholder="Agenda, notes, or what attendees should bring..."
          />
        </div>
      </div>

      <div className="cu-events-modal-footer">
        <button
          type="button"
          className="cu-btn"
          onClick={onClose}
          disabled={isSubmitting}
        >
          Cancel
        </button>
        {!isCancelledEvent && (
          <button
            type="submit"
            className="cu-btn cu-btn--primary"
            disabled={isSubmitting}
          >
            {isSubmitting
              ? mode === 'edit'
                ? 'Saving...'
                : 'Creating...'
              : mode === 'edit'
                ? 'Save Changes'
                : 'Create Event'}
          </button>
        )}
      </div>
    </form>
  );
}

export function EventFormModal({
  isOpen,
  mode,
  initialGroupId,
  initialEvent,
  isLoadingInitial,
  loadError,
  submitError,
  isSubmitting,
  onClose,
  onCreate,
  onUpdate,
}: EventFormModalProps) {
  if (!isOpen) {
    return null;
  }

  const isReady = mode === 'create' || (!isLoadingInitial && !loadError && initialEvent !== null);
  const initialValues = buildInitialValues(mode, initialGroupId, initialEvent);
  const formKey = `${mode}-${initialEvent?.id ?? 'new'}-${initialEvent?.updatedAt ?? ''}-${initialGroupId}`;

  return (
    <div
      className="cu-events-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="event-form-title"
    >
      <div className="cu-events-modal">
        <div className="cu-events-modal-header">
          <h2 id="event-form-title">
            {mode === 'edit' ? 'Edit Event' : 'Create Event'}
          </h2>
          <button
            type="button"
            className="cu-btn cu-btn--sm"
            onClick={onClose}
            disabled={isSubmitting}
          >
            Close
          </button>
        </div>

        {isLoadingInitial && (
          <p className="cu-muted" role="status">
            Loading event details...
          </p>
        )}

        {loadError && (
          <StatusNotice
            title="Unable to Load Event"
            message={loadError}
            tone="danger"
          />
        )}

        {isReady && (
          <EventFormBody
            key={formKey}
            mode={mode}
            initialValues={initialValues}
            initialEventId={initialEvent?.id}
            isCancelledEvent={initialEvent?.status === 'CANCELLED'}
            hasFixedGroupId={Boolean(initialGroupId)}
            submitError={submitError}
            isSubmitting={isSubmitting}
            onClose={onClose}
            onCreate={onCreate}
            onUpdate={onUpdate}
          />
        )}
      </div>
    </div>
  );
}
