import type { UserProfile } from '../types';

interface ProfileViewProps {
  profile: UserProfile;
  onEdit: () => void;
}

/**
 * Read-only profile card. Reuses shared 'cu-*' classes and the muted text
 * convention from src/shared/styles/global.css instead of new styling.
 */
export function ProfileView({ profile, onEdit }: ProfileViewProps) {
  return (
    <section className="cu-card" aria-label="Profile details">
      <h2>Profile</h2>

      <dl>
        <dt>Full name</dt>
        <dd>{profile.fullName}</dd>

        <dt>Email</dt>
        <dd className="cu-muted">{profile.email}</dd>

        <dt>Bio</dt>
        <dd>{profile.bio && profile.bio.length > 0 ? profile.bio : 'No bio yet.'}</dd>

        <dt>Profile image</dt>
        <dd>{profile.profileImage && profile.profileImage.length > 0 ? profile.profileImage : 'None set.'}</dd>
      </dl>

      <button type="button" className="cu-btn cu-btn--primary" onClick={onEdit}>
        Edit profile
      </button>
    </section>
  );
}
