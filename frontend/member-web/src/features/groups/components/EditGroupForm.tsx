import { useState, type FormEvent } from 'react';
import type { GroupDetails, UpdateGroupRequest } from '../types';

/** Mirrors Group Service validation limits (name 255, description 2000). */
const NAME_MAX_LENGTH = 255;
const DESCRIPTION_MAX_LENGTH = 2000;

interface EditGroupFormProps {
  group: GroupDetails;
  updating: boolean;
  onUpdate: (groupId: string, request: UpdateGroupRequest) => void;
  onCancel: () => void;
}

interface EditGroupFormErrors {
  name?: string;
  description?: string;
}

/**
 * Controlled edit-group form. Always submits PUT /api/groups/{groupId} via
 * onUpdate using the existing group's ID — never creates a new group.
 */
export function EditGroupForm({
  group,
  updating,
  onUpdate,
  onCancel,
}: EditGroupFormProps) {
  const [name, setName] = useState(group.name);
  const [description, setDescription] = useState(group.description ?? '');
  const [errors, setErrors] = useState<EditGroupFormErrors>({});

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (updating) {
      return;
    }

    const nextErrors: EditGroupFormErrors = {};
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

    onUpdate(group.groupId, {
      name: name.trim(),
      description: description.trim(),
    });
  }

  return (
    <section className="cu-card cu-group-form-card" aria-label={`Edit group ${group.name}`}>
      <div className="cu-group-form-head">
        <h2 className="cu-panel-title">Edit group</h2>
        <p className="cu-muted cu-group-form-sub">
          Update the name or description for this group. Existing members and roles stay unchanged.
        </p>
      </div>
      <form className="cu-form" onSubmit={handleSubmit} noValidate>
        <div className="cu-field">
          <div className="cu-field-label-row">
            <label className="cu-label" htmlFor="edit-group-name">
              Group name
            </label>
            <span className="cu-group-meta-text" aria-hidden="true">
              {name.length} / {NAME_MAX_LENGTH}
            </span>
          </div>
          <input
            id="edit-group-name"
            name="name"
            className={errors.name ? 'cu-input cu-input--error' : 'cu-input'}
            value={name}
            disabled={updating}
            autoFocus
            aria-invalid={Boolean(errors.name) || undefined}
            aria-describedby={errors.name ? 'edit-group-name-error' : undefined}
            onChange={(event) => setName(event.target.value)}
          />
          {errors.name ? (
            <span id="edit-group-name-error" className="cu-field-error" role="alert">
              {errors.name}
            </span>
          ) : null}
        </div>

        <div className="cu-field">
          <div className="cu-field-label-row">
            <label className="cu-label" htmlFor="edit-group-description">
              Description
            </label>
            <span className="cu-group-meta-text" aria-hidden="true">
              {description.length} / {DESCRIPTION_MAX_LENGTH}
            </span>
          </div>
          <textarea
            id="edit-group-description"
            name="description"
            rows={3}
            className={
              errors.description
                ? 'cu-input cu-textarea cu-input--error'
                : 'cu-input cu-textarea'
            }
            placeholder="What is this group for? (optional)"
            value={description}
            disabled={updating}
            aria-invalid={Boolean(errors.description) || undefined}
            aria-describedby={errors.description ? 'edit-group-description-error' : undefined}
            onChange={(event) => setDescription(event.target.value)}
          />
          {errors.description ? (
            <span id="edit-group-description-error" className="cu-field-error" role="alert">
              {errors.description}
            </span>
          ) : null}
        </div>

        <div className="cu-group-form-actions">
          <button
            type="submit"
            className="cu-btn cu-btn--primary"
            disabled={updating}
          >
            {updating ? 'Saving...' : 'Save changes'}
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--ghost"
            onClick={onCancel}
            disabled={updating}
          >
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
