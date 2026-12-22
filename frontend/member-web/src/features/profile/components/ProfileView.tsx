import { useState } from 'react';
import { getMemberInitials } from '../../groups/utils/memberProfiles';
import type { UserProfile } from '../types';

interface ProfileViewProps {
  profile: UserProfile;
  onEdit: () => void;
  onChangePassword?: () => void;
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
 * Modern social-style profile card reusing shared 'cu-*' design tokens.
 */
export function ProfileView({ profile, onEdit, onChangePassword }: ProfileViewProps) {
  const [failedImageUrl, setFailedImageUrl] = useState<string | null>(null);
  const canPreviewImage =
    isSafeImageUrl(profile.profileImage) && failedImageUrl !== profile.profileImage;
  const initials = getMemberInitials(profile.fullName, profile.email) ?? 'CU';

  return (
    <section
      className="cu-card"
      aria-label="Profile details"
      style={{ padding: 0, overflow: 'hidden' }}
    >
      {/* Calm deep teal header banner */}
      <div
        aria-hidden="true"
        style={{
          height: '80px',
          background: 'var(--cu-teal)',
          borderBottom: '1px solid var(--cu-color-border)',
        }}
      />

      <div style={{ padding: '0 1.5rem 1.5rem' }}>
        <div
          style={{
            display: 'flex',
            flexWrap: 'wrap',
            alignItems: 'flex-end',
            justifyContent: 'space-between',
            gap: '1rem',
            marginTop: '-34px',
            marginBottom: '1.25rem',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'flex-end', gap: '1rem' }}>
            {canPreviewImage ? (
              <img
                src={profile.profileImage!}
                alt={`${profile.fullName}'s profile`}
                referrerPolicy="no-referrer"
                onError={() => setFailedImageUrl(profile.profileImage)}
                style={{
                  width: '76px',
                  height: '76px',
                  borderRadius: '50%',
                  objectFit: 'cover',
                  border: '3px solid var(--cu-color-surface, #ffffff)',
                  boxShadow: '0 4px 12px rgba(15, 23, 42, 0.1)',
                  flexShrink: 0,
                  background: '#ffffff',
                }}
              />
            ) : (
              <div
                aria-hidden="true"
                style={{
                  width: '76px',
                  height: '76px',
                  borderRadius: '50%',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  fontSize: '1.5rem',
                  fontWeight: 700,
                  color: 'var(--cu-on-amber)',
                  background: 'var(--cu-amber)',
                  border: '3px solid var(--cu-color-surface)',
                  boxShadow: 'var(--cu-shadow-sm)',
                  flexShrink: 0,
                }}
              >
                {initials}
              </div>
            )}

            <div style={{ paddingBottom: '0.25rem' }}>
              <h2 style={{ margin: 0, fontSize: '1.375rem', letterSpacing: '-0.02em' }}>
                {profile.fullName}
              </h2>
              <p className="cu-muted" style={{ margin: '0.15rem 0 0', fontSize: '0.9rem' }}>
                {profile.email}
              </p>
            </div>
          </div>

          <div style={{ display: 'flex', gap: '0.5rem', flexWrap: 'wrap' }}>
            <button type="button" className="cu-btn cu-btn--primary" onClick={onEdit}>
              Edit profile
            </button>
            {onChangePassword ? (
              <button type="button" className="cu-btn" onClick={onChangePassword}>
                Change password
              </button>
            ) : null}
          </div>
        </div>

        <dl
          style={{
            display: 'grid',
            gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))',
            gap: '1rem 1.5rem',
            margin: 0,
            paddingTop: '1.25rem',
            borderTop: '1px solid var(--cu-color-border)',
          }}
        >
          <div>
            <dt className="cu-muted" style={{ fontSize: '0.8rem', fontWeight: 600, marginBottom: '0.25rem' }}>
              Full name
            </dt>
            <dd style={{ margin: 0, fontWeight: 500 }}>{profile.fullName}</dd>
          </div>

          <div>
            <dt className="cu-muted" style={{ fontSize: '0.8rem', fontWeight: 600, marginBottom: '0.25rem' }}>
              Email
            </dt>
            <dd className="cu-muted" style={{ margin: 0 }}>
              {profile.email}
            </dd>
          </div>

          <div style={{ gridColumn: '1 / -1' }}>
            <dt className="cu-muted" style={{ fontSize: '0.8rem', fontWeight: 600, marginBottom: '0.25rem' }}>
              Bio
            </dt>
            <dd style={{ margin: 0, lineHeight: 1.55 }}>
              {profile.bio && profile.bio.length > 0 ? profile.bio : 'No bio yet.'}
            </dd>
          </div>

          <div style={{ gridColumn: '1 / -1' }}>
            <dt className="cu-muted" style={{ fontSize: '0.8rem', fontWeight: 600, marginBottom: '0.25rem' }}>
              Profile image
            </dt>
            <dd className="cu-muted" style={{ margin: 0, wordBreak: 'break-word' }}>
              {profile.profileImage && profile.profileImage.length > 0
                ? profile.profileImage
                : 'None set.'}
            </dd>
          </div>
        </dl>
      </div>
    </section>
  );
}
