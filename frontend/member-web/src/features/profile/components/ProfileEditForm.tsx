import { useEffect, useRef, useState, type DragEvent, type FormEvent } from 'react';
import { ApiClientError } from '../../../shared/api/apiError';
import { getMemberInitials } from '../../groups/utils/memberProfiles';
import { uploadProfileAvatar } from '../api/profileApi';
import type { UserProfile, UserProfileUpdateRequest } from '../types';

/** Mirrors the User Service request validation (VARCHAR(255) columns). */
const FIELD_MAX_LENGTH = 255;
const MAX_AVATAR_BYTES = 5 * 1024 * 1024;
const ALLOWED_MIME_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);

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

function isSafeImageUrl(value: string): boolean {
  const trimmed = value.trim();
  return (
    trimmed.startsWith('https://') ||
    trimmed.startsWith('http://') ||
    (trimmed.startsWith('/') && !trimmed.startsWith('//'))
  );
}

function LockIcon() {
  return (
    <svg
      width="16"
      height="16"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.9"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <rect x="4" y="11" width="16" height="10" rx="2" />
      <path d="M8 11V7a4 4 0 0 1 8 0v4" />
    </svg>
  );
}

/**
 * Controlled edit form for the profile feature using the shared CircleUp input system,
 * supporting both device avatar upload (resized 512x512 server-side) and direct URL.
 */
export function ProfileEditForm({ profile, saving, onSave, onCancel }: ProfileEditFormProps) {
  const [fullName, setFullName] = useState(profile.fullName);
  const [bio, setBio] = useState(profile.bio ?? '');
  const [profileImage, setProfileImage] = useState(profile.profileImage ?? '');
  const [imageTab, setImageTab] = useState<'upload' | 'url'>(
    profile.profileImage?.startsWith('http') ? 'url' : 'upload',
  );
  const [localPreviewUrl, setLocalPreviewUrl] = useState<string | null>(null);
  const [failedPreviewUrl, setFailedPreviewUrl] = useState<string | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState(0);
  const [uploadError, setUploadError] = useState<string | null>(null);
  const [dragActive, setDragActive] = useState(false);
  const [errors, setErrors] = useState<FieldErrors>({});
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    return () => {
      if (localPreviewUrl) {
        URL.revokeObjectURL(localPreviewUrl);
      }
    };
  }, [localPreviewUrl]);

  const trimmedName = fullName.trim();
  const trimmedBio = bio.trim();
  const trimmedImage = profileImage.trim();

  const isDirty =
    trimmedName !== profile.fullName ||
    trimmedBio !== (profile.bio ?? '') ||
    trimmedImage !== (profile.profileImage ?? '');

  const previewCandidate = localPreviewUrl || trimmedImage;
  const showImagePreview =
    previewCandidate.length > 0 &&
    (Boolean(localPreviewUrl) || isSafeImageUrl(previewCandidate)) &&
    failedPreviewUrl !== previewCandidate;
  const urlLoadFailed =
    imageTab === 'url' &&
    trimmedImage.length > 0 &&
    isSafeImageUrl(trimmedImage) &&
    failedPreviewUrl === trimmedImage;

  const initials = getMemberInitials(fullName || profile.fullName, profile.email) ?? 'CU';

  function clearLocalPreview() {
    if (localPreviewUrl) {
      URL.revokeObjectURL(localPreviewUrl);
      setLocalPreviewUrl(null);
    }
  }

  async function handleFileSelected(file: File | null | undefined) {
    if (!file) {
      return;
    }
    setUploadError(null);
    if (errors.profileImage) {
      setErrors((prev) => ({ ...prev, profileImage: undefined }));
    }

    if (!ALLOWED_MIME_TYPES.has(file.type)) {
      setUploadError('Only JPG, PNG, and WebP images are allowed.');
      return;
    }
    if (file.size > MAX_AVATAR_BYTES) {
      setUploadError('Profile image must be 5 MB or smaller.');
      return;
    }

    clearLocalPreview();
    const objectUrl = URL.createObjectURL(file);
    setLocalPreviewUrl(objectUrl);
    setFailedPreviewUrl(null);
    setUploading(true);
    setUploadProgress(5);

    try {
      const result = await uploadProfileAvatar(file, (percent) => {
        setUploadProgress(percent);
      });
      setProfileImage(result.avatarUrl);
      setUploadProgress(100);
    } catch (err) {
      clearLocalPreview();
      if (err instanceof ApiClientError && err.message) {
        setUploadError(err.message);
      } else if (err instanceof Error && err.message) {
        setUploadError(err.message);
      } else {
        setUploadError('Unable to upload image right now. Please try again.');
      }
    } finally {
      setUploading(false);
    }
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setDragActive(false);
    const file = event.dataTransfer.files?.[0];
    void handleFileSelected(file);
  }

  function handleRemoveImage() {
    clearLocalPreview();
    setProfileImage('');
    setUploadError(null);
    setUploadProgress(0);
    setFailedPreviewUrl(null);
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
  }

  function validate(): FieldErrors {
    const nextErrors: FieldErrors = {};

    if (trimmedName.length === 0) {
      nextErrors.fullName = 'fullName must not be blank';
    } else if (trimmedName.length > FIELD_MAX_LENGTH) {
      nextErrors.fullName = 'fullName must be at most 255 characters';
    }

    if (trimmedBio.length > FIELD_MAX_LENGTH) {
      nextErrors.bio = 'bio must be at most 255 characters';
    }

    if (trimmedImage.length > FIELD_MAX_LENGTH) {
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

    const request: UserProfileUpdateRequest = {};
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
    <section className="cu-card cu-edit-profile-card" aria-label="Edit profile">
      <h2 style={{ margin: '0 0 24px', fontSize: '1.35rem' }}>Edit profile</h2>

      <form className="cu-edit-profile-form" onSubmit={handleSubmit} noValidate>
        <div className="cu-edit-field">
          <label className="cu-edit-label" htmlFor="profile-fullName">
            Full name
          </label>
          <input
            id="profile-fullName"
            type="text"
            className={errors.fullName ? 'cu-input cu-input--error' : 'cu-input'}
            value={fullName}
            disabled={saving}
            onChange={(event) => {
              setFullName(event.target.value);
              clearFieldError('fullName');
            }}
            aria-invalid={errors.fullName ? 'true' : 'false'}
          />
          <div className="cu-edit-meta-row">
            {errors.fullName ? (
              <p className="cu-field-error" role="alert" style={{ margin: 0 }}>
                {errors.fullName}
              </p>
            ) : (
              <span />
            )}
            <p className="cu-edit-counter">
              {fullName.length}/{FIELD_MAX_LENGTH}
            </p>
          </div>
        </div>

        <div className="cu-edit-field">
          <label className="cu-edit-label" htmlFor="profile-email">
            Email
          </label>
          <div className="cu-readonly-email-wrap">
            <span className="cu-readonly-email-icon">
              <LockIcon />
            </span>
            <input
              id="profile-email"
              type="email"
              className="cu-input"
              value={profile.email}
              readOnly
              disabled
            />
          </div>
          <p className="cu-field-hint" style={{ margin: 0 }}>
            Email is managed by the authentication service.
          </p>
        </div>

        <div className="cu-edit-field">
          <label className="cu-edit-label" htmlFor="profile-bio">
            Bio
          </label>
          <textarea
            id="profile-bio"
            className={errors.bio ? 'cu-textarea cu-input--error' : 'cu-textarea'}
            value={bio}
            disabled={saving}
            placeholder="Tell your circle a bit about yourself"
            onChange={(event) => {
              setBio(event.target.value);
              clearFieldError('bio');
            }}
            aria-invalid={errors.bio ? 'true' : 'false'}
          />
          <div className="cu-edit-meta-row">
            {errors.bio ? (
              <p className="cu-field-error" role="alert" style={{ margin: 0 }}>
                {errors.bio}
              </p>
            ) : (
              <span />
            )}
            <p className="cu-edit-counter">
              {bio.length}/{FIELD_MAX_LENGTH}
            </p>
          </div>
        </div>

        <div className="cu-edit-field">
          <span className="cu-edit-label">Profile image</span>

          <div className="cu-avatar-picker">
            {showImagePreview ? (
              <img
                src={previewCandidate}
                alt="Profile preview"
                className="cu-avatar-preview-64"
                referrerPolicy="no-referrer"
                onError={() => setFailedPreviewUrl(previewCandidate)}
              />
            ) : (
              <span className="cu-avatar-preview-64" aria-hidden="true">
                {initials}
              </span>
            )}

            <div className="cu-avatar-picker-body">
              <div className="cu-avatar-tabs" role="tablist" aria-label="Profile image source">
                <button
                  type="button"
                  role="tab"
                  aria-selected={imageTab === 'upload'}
                  className={
                    imageTab === 'upload'
                      ? 'cu-avatar-tab cu-avatar-tab--active'
                      : 'cu-avatar-tab'
                  }
                  onClick={() => setImageTab('upload')}
                >
                  Upload photo
                </button>
                <button
                  type="button"
                  role="tab"
                  aria-selected={imageTab === 'url'}
                  className={
                    imageTab === 'url'
                      ? 'cu-avatar-tab cu-avatar-tab--active'
                      : 'cu-avatar-tab'
                  }
                  onClick={() => setImageTab('url')}
                >
                  Use URL
                </button>
              </div>

              {imageTab === 'upload' ? (
                <div
                  className={
                    dragActive ? 'cu-avatar-dropzone cu-avatar-dropzone--active' : 'cu-avatar-dropzone'
                  }
                  onDragOver={(e) => {
                    e.preventDefault();
                    setDragActive(true);
                  }}
                  onDragLeave={() => setDragActive(false)}
                  onDrop={handleDrop}
                >
                  <input
                    ref={fileInputRef}
                    id="profile-image-file"
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    hidden
                    onChange={(event) => {
                      const file = event.target.files?.[0];
                      void handleFileSelected(file);
                    }}
                  />
                  <div className="cu-avatar-dropzone-actions">
                    <button
                      type="button"
                      className="cu-btn cu-btn--sm"
                      disabled={saving || uploading}
                      onClick={() => fileInputRef.current?.click()}
                    >
                      {uploading ? 'Uploading...' : 'Choose file'}
                    </button>
                    {(trimmedImage || localPreviewUrl) && (
                      <button
                        type="button"
                        className="cu-btn cu-btn--ghost cu-btn--sm"
                        disabled={saving || uploading}
                        onClick={handleRemoveImage}
                      >
                        Remove
                      </button>
                    )}
                  </div>
                  <span className="cu-field-hint">
                    Drag &amp; drop or choose JPG, PNG, or WebP (max 5 MB)
                  </span>

                  {uploading ? (
                    <div className="cu-upload-progress" role="progressbar" aria-valuenow={uploadProgress} aria-valuemin={0} aria-valuemax={100}>
                      <div
                        className="cu-upload-progress-bar"
                        style={{ width: `${uploadProgress}%` }}
                      />
                    </div>
                  ) : null}

                  {uploadError ? (
                    <p className="cu-field-error" role="alert" style={{ margin: 0 }}>
                      {uploadError}
                    </p>
                  ) : null}
                </div>
              ) : (
                <div>
                  <label className="cu-sr-only" htmlFor="profile-image">
                    Profile image
                  </label>
                  <input
                    id="profile-image"
                    type="url"
                    className={errors.profileImage ? 'cu-input cu-input--error' : 'cu-input'}
                    placeholder="https://..."
                    value={profileImage}
                    disabled={saving}
                    onChange={(event) => {
                      clearLocalPreview();
                      setProfileImage(event.target.value);
                      setFailedPreviewUrl(null);
                      clearFieldError('profileImage');
                    }}
                    aria-invalid={errors.profileImage ? 'true' : 'false'}
                  />
                  <div className="cu-edit-meta-row" style={{ marginTop: '6px' }}>
                    {errors.profileImage ? (
                      <p className="cu-field-error" role="alert" style={{ margin: 0 }}>
                        {errors.profileImage}
                      </p>
                    ) : urlLoadFailed ? (
                      <p className="cu-field-error" role="alert" style={{ margin: 0 }}>
                        This image could not be loaded. Check the URL.
                      </p>
                    ) : (
                      <span />
                    )}
                    <p className="cu-edit-counter">
                      {profileImage.length}/{FIELD_MAX_LENGTH}
                    </p>
                  </div>
                </div>
              )}
            </div>
          </div>
        </div>

        <div className="cu-edit-actions">
          <button
            type="button"
            className="cu-btn"
            onClick={onCancel}
            disabled={saving || uploading}
          >
            Cancel
          </button>
          <button
            type="submit"
            className="cu-btn cu-btn--primary"
            disabled={saving || uploading || !isDirty}
          >
            {saving ? 'Saving...' : 'Save changes'}
          </button>
        </div>
      </form>
    </section>
  );
}
