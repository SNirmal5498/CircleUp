import { useState, type FormEvent } from 'react';
import type { CreateGroupRequest } from '../types';

/** Mirrors Group Service validation limits (name 255, description 2000). */
const NAME_MAX_LENGTH = 255;
const DESCRIPTION_MAX_LENGTH = 2000;

interface CreateGroupFormProps {
  createdByUserId: string;
  creating: boolean;
  onCreate: (request: CreateGroupRequest) => void;
  onCancel: () => void;
}

interface CreateGroupFormErrors {
  name?: string;
  description?: string;
}

/**
 * Controlled create-group form. Validation mirrors the backend DTO rules so
 * invalid input is stopped in the browser with inline messages; the backend
 * remains authoritative for anything that still slips through.
 */
export function CreateGroupForm({
  createdByUserId,
  creating,
  onCreate,
  onCancel,
}: CreateGroupFormProps) {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [errors, setErrors] = useState<CreateGroupFormErrors>({});

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (creating) {
      return;
    }

    const nextErrors: CreateGroupFormErrors = {};
    if (name.trim().length === 0) {
      nextErrors.name = 'Group name is required.';
    } else if (name.length > NAME_MAX_LENGTH) {
      nextErrors.name = `Group name must not exceed ${NAME_MAX_LENGTH} characters.`;
    }
    if (description.length > DESCRIPTION_MAX_LENGTH) {
      nextErrors.description = `Description must not exceed ${DESCRIPTION_MAX_LENGTH} characters.`;
    }

    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) {
      return;
    }

    onCreate({
      name: name.trim(),
      description: description.trim().length > 0 ? description.trim() : undefined,
      createdByUserId,
    });
  }

  return (
    <section className="cu-card cu-group-form-card" aria-label="Create a new group">
      <div className="cu-group-form-head">
        <h2 className="cu-panel-title">Create a group</h2>
        <p className="cu-muted cu-group-form-sub">
          Give your circle a clear name and an optional description.
        </p>
      </div>
      <form className="cu-form" onSubmit={handleSubmit} noValidate>
        <div className="cu-field">
          <div className="cu-field-label-row">
            <label className="cu-label" htmlFor="group-name">
              Group name
            </label>
            <span className="cu-group-meta-text" aria-hidden="true">
              {name.length} / {NAME_MAX_LENGTH}
            </span>
          </div>
          <input
            id="group-name"
            name="name"
            className={errors.name ? 'cu-input cu-input--error' : 'cu-input'}
            placeholder="e.g. Weekend Hikers, Flat 4B"
            value={name}
            disabled={creating}
            autoFocus
            aria-invalid={Boolean(errors.name) || undefined}
            aria-describedby={errors.name ? 'group-name-error' : undefined}
            onChange={(event) => setName(event.target.value)}
          />
          {errors.name ? (
            <span id="group-name-error" className="cu-field-error" role="alert">
              {errors.name}
            </span>
          ) : null}
        </div>

        <div className="cu-field">
          <div className="cu-field-label-row">
            <label className="cu-label" htmlFor="group-description">
              Description
            </label>
            <span className="cu-group-meta-text" aria-hidden="true">
              {description.length} / {DESCRIPTION_MAX_LENGTH}
            </span>
          </div>
          <textarea
            id="group-description"
            name="description"
            rows={3}
            className={
              errors.description
                ? 'cu-input cu-textarea cu-input--error'
                : 'cu-input cu-textarea'
            }
            placeholder="What is this group for? (optional)"
            value={description}
            disabled={creating}
            aria-invalid={Boolean(errors.description) || undefined}
            aria-describedby={errors.description ? 'group-description-error' : undefined}
            onChange={(event) => setDescription(event.target.value)}
          />
          {errors.description ? (
            <span id="group-description-error" className="cu-field-error" role="alert">
              {errors.description}
            </span>
          ) : null}
        </div>

        <div className="cu-group-form-actions">
          <button
            type="submit"
            className="cu-btn cu-btn--primary"
            disabled={creating}
          >
            {creating ? 'Creating...' : 'Create group'}
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--ghost"
            onClick={onCancel}
            disabled={creating}
          >
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
