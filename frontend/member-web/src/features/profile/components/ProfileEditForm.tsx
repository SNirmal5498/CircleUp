import { useState, type FormEvent } from 'react';
import type { UserProfile, UserProfileUpdateRequest } from '../types';

/** Mirrors the User Service request validation (VARCHAR(255) columns). */
const FIELD_MAX_LENGTH = 255;

interface ProfileEditFormProps {
  profile: UserProfile;
  saving: boolean;
  onSave: (request: UserProfileUpdateRequest) => void;
  onCancel: () => void;
}

interface FieldErrors {
  fullName?: string;
  bio?: string;
  profileImage?: string;
}

/**
 * Controlled edit form for the profile feature.
 *
 * State: local field values + field-level errors. Validation rules match the
 * backend DTOs so invalid submissions are stopped in the browser with inline
 * messages; the backend remains the authority for anything that slips through.
 */
export function ProfileEditForm({ profile, saving, onSave, onCancel }: ProfileEditFormProps) {
  const [fullName, setFullName] = useState(profile.fullName);
  const [bio, setBio] = useState(profile.bio ?? '');
  const [profileImage, setProfileImage] = useState(profile.profileImage ?? '');
  const [errors, setErrors] = useState<FieldErrors>({});

  function validate(): FieldErrors {
    const nextErrors: FieldErrors = {};

    if (fullName.trim().length === 0) {
      nextErrors.fullName = 'fullName must not be blank';
    } else if (fullName.trim().length > FIELD_MAX_LENGTH) {
      nextErrors.fullName = 'fullName must be at most 255 characters';
    }

    if (bio.trim().length > FIELD_MAX_LENGTH) {
      nextErrors.bio = 'bio must be at most 255 characters';
    }

    if (profileImage.trim().length > FIELD_MAX_LENGTH) {
      nextErrors.profileImage = 'profileImage must be at most 255 characters';
    }

    return nextErrors;
  }

  function clearFieldError(field: keyof FieldErrors) {
    if (errors[field]) {
      setErrors((prev) => ({ ...prev, [field]: undefined }));
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();

    const nextErrors = validate();
    setErrors(nextErrors);
    if (Object.keys(nextErrors).length > 0) {
      return;
    }

    // Only send fields that actually changed; the backend treats missing
    // fields as "leave unchanged".
    const request: UserProfileUpdateRequest = {};
    const trimmedName = fullName.trim();
    const trimmedBio = bio.trim();
    const trimmedImage = profileImage.trim();

    if (trimmedName !== profile.fullName) {
      request.fullName = trimmedName;
    }
    if (trimmedBio !== (profile.bio ?? '')) {
      request.bio = trimmedBio;
    }
    if (trimmedImage !== (profile.profileImage ?? '')) {
      request.profileImage = trimmedImage;
    }

    onSave(request);
  }

  return (
    <section className="cu-card" aria-label="Edit profile">
      <h2>Edit profile</h2>
      <form onSubmit={handleSubmit} noValidate>
        <div style={{ marginBottom: '0.75rem' }}>
          <label htmlFor="profile-fullName">Full name</label>
          <input
            id="profile-fullName"
            value={fullName}
            disabled={saving}
            onChange={(event) => {
              setFullName(event.target.value);
              clearFieldError('fullName');
            }}
            aria-invalid={errors.fullName ? 'true' : 'false'}
          />
          <p className="cu-muted" style={{ margin: '0.2rem 0 0', fontSize: '0.85em' }}>
            {fullName.length}/{FIELD_MAX_LENGTH}
          </p>
          {errors.fullName ? <p role="alert">{errors.fullName}</p> : null}
        </div>

        <div style={{ marginBottom: '0.75rem' }}>
          <label htmlFor="profile-email">Email</label>
          <input id="profile-email" value={profile.email} readOnly disabled />
          <p className="cu-muted" style={{ margin: '0.2rem 0 0' }}>
            Email is managed by the authentication service.
          </p>
        </div>

        <div style={{ marginBottom: '0.75rem' }}>
          <label htmlFor="profile-bio">Bio</label>
          <textarea
            id="profile-bio"
            value={bio}
            disabled={saving}
            onChange={(event) => {
              setBio(event.target.value);
              clearFieldError('bio');
            }}
            aria-invalid={errors.bio ? 'true' : 'false'}
          />
          <p className="cu-muted" style={{ margin: '0.2rem 0 0', fontSize: '0.85em' }}>
            {bio.length}/{FIELD_MAX_LENGTH}
          </p>
          {errors.bio ? <p role="alert">{errors.bio}</p> : null}
        </div>

        <div style={{ marginBottom: '1rem' }}>
          <label htmlFor="profile-image">Profile image</label>
          <input
            id="profile-image"
            value={profileImage}
            disabled={saving}
            onChange={(event) => {
              setProfileImage(event.target.value);
              clearFieldError('profileImage');
            }}
            aria-invalid={errors.profileImage ? 'true' : 'false'}
          />
          <p className="cu-muted" style={{ margin: '0.2rem 0 0', fontSize: '0.85em' }}>
            {profileImage.length}/{FIELD_MAX_LENGTH} — optional URL (https://...) or path
          </p>
          {errors.profileImage ? <p role="alert">{errors.profileImage}</p> : null}
        </div>

        <div style={{ display: 'flex', gap: '0.5rem' }}>
          <button
            type="submit"
            className="cu-btn cu-btn--primary"
            disabled={saving}
          >
            {saving ? 'Saving...' : 'Save changes'}
          </button>
          <button type="button" className="cu-btn" onClick={onCancel} disabled={saving}>
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
