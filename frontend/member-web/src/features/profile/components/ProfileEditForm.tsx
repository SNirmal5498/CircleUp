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
    } else if (fullName.length > FIELD_MAX_LENGTH) {
      nextErrors.fullName = 'fullName must be at most 255 characters';
    }

    if (bio.length > FIELD_MAX_LENGTH) {
      nextErrors.bio = 'bio must be at most 255 characters';
    }

    if (profileImage.length > FIELD_MAX_LENGTH) {
      nextErrors.profileImage = 'profileImage must be at most 255 characters';
    }

    return nextErrors;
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
    if (fullName !== profile.fullName) {
      request.fullName = fullName.trim();
    }
    if (bio !== (profile.bio ?? '')) {
      request.bio = bio.trim();
    }
    if (profileImage !== (profile.profileImage ?? '')) {
      request.profileImage = profileImage.trim();
    }

    onSave(request);
  }

  return (
    <section className="cu-card" aria-label="Edit profile">
      <h2>Edit profile</h2>
      <form onSubmit={handleSubmit} noValidate>
        <div>
          <label htmlFor="profile-fullName">Full name</label>
          <input
            id="profile-fullName"
            value={fullName}
            onChange={(event) => setFullName(event.target.value)}
            aria-invalid={errors.fullName ? 'true' : 'false'}
          />
          {errors.fullName ? <p role="alert">{errors.fullName}</p> : null}
        </div>

        <div>
          <label htmlFor="profile-email">Email</label>
          <input id="profile-email" value={profile.email} readOnly disabled />
          <p className="cu-muted">Email is managed by the authentication service.</p>
        </div>

        <div>
          <label htmlFor="profile-bio">Bio</label>
          <textarea
            id="profile-bio"
            value={bio}
            onChange={(event) => setBio(event.target.value)}
            aria-invalid={errors.bio ? 'true' : 'false'}
          />
          {errors.bio ? <p role="alert">{errors.bio}</p> : null}
        </div>

        <div>
          <label htmlFor="profile-image">Profile image</label>
          <input
            id="profile-image"
            value={profileImage}
            onChange={(event) => setProfileImage(event.target.value)}
            aria-invalid={errors.profileImage ? 'true' : 'false'}
          />
          {errors.profileImage ? <p role="alert">{errors.profileImage}</p> : null}
        </div>

        <div>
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
