import { useState } from 'react';
import type { UserProfile } from '../types';

interface ProfileViewProps {
  profile: UserProfile;
  onEdit: () => void;
}

function isSafeImageUrl(value: string | null): value is string {
  if (!value) {
    return false;
  }
  const trimmed = value.trim();
  return (
    trimmed.startsWith('https://') ||
    trimmed.startsWith('http://') ||
    (trimmed.startsWith('/') && !trimmed.startsWith('//'))
  );
}

/**
 * Read-only profile card. Reuses shared 'cu-*' classes and the muted text
 * convention from src/shared/styles/global.css instead of introducing duplicate styles.
 */
export function ProfileView({ profile, onEdit }: ProfileViewProps) {
  const [failedImageUrl, setFailedImageUrl] = useState<string | null>(null);
  const canPreviewImage =
    isSafeImageUrl(profile.profileImage) && failedImageUrl !== profile.profileImage;

  return (
    <section className="cu-card" aria-label="Profile details">
      <div style={{ display: 'flex', alignItems: 'center', gap: '1rem', marginBottom: '1rem' }}>
        {canPreviewImage ? (
          <img
            src={profile.profileImage!}
            alt={`${profile.fullName}'s profile`}
            referrerPolicy="no-referrer"
            onError={() => setFailedImageUrl(profile.profileImage)}
            style={{
              width: '56px',
              height: '56px',
              borderRadius: '50%',
              objectFit: 'cover',
              flexShrink: 0,
            }}
          />
        ) : null}
        <div>
          <h2 style={{ margin: 0 }}>{profile.fullName}</h2>
          <p className="cu-muted" style={{ margin: '0.15rem 0 0' }}>
            {profile.email}
          </p>
        </div>
      </div>

      <dl>
        <dt>Full name</dt>
        <dd>{profile.fullName}</dd>

        <dt>Email</dt>
        <dd className="cu-muted">{profile.email}</dd>

        <dt>Bio</dt>
        <dd>{profile.bio && profile.bio.length > 0 ? profile.bio : 'No bio yet.'}</dd>

        <dt>Profile image</dt>
        <dd>
          {profile.profileImage && profile.profileImage.length > 0
            ? profile.profileImage
            : 'None set.'}
        </dd>
      </dl>

      <button type="button" className="cu-btn cu-btn--primary" onClick={onEdit}>
        Edit profile
      </button>
    </section>
  );
}
