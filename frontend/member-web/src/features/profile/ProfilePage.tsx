import { useEffect, useState } from 'react';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { ApiClientError } from '../../shared/api/apiError';
import { fetchUserProfile, updateUserProfile } from './api/profileApi';
import { ProfileView } from './components/ProfileView';
import { ProfileEditForm } from './components/ProfileEditForm';
import type { UserProfile, UserProfileUpdateRequest } from './types';

interface ProfilePageProps {
  /**
   * Identifier of the profile to display. Once Agent 1's authentication
   * contract guarantees that AuthUser.id is the User Service profile id,
   * the registered route can pass useAuth().user?.id here instead of a prop.
   */
  userId: string;
}

type LoadState = 'loading' | 'ready' | 'error';

/**
 * Profile feature page: owns the loading/ready/error state machine, edit
 * toggle, save orchestration and user-facing notices. All HTTP concerns stay
 * inside profileApi.ts; rendering stays in ProfileView/ProfileEditForm.
 */
export function ProfilePage({ userId }: ProfilePageProps) {
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [loadState, setLoadState] = useState<LoadState>('loading');
  const [loadError, setLoadError] = useState<string>('');

  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState<{ title: string; message: string } | null>(null);
  const [saveError, setSaveError] = useState<string>('');

  useEffect(() => {
    let cancelled = false;

    const loadProfile = async () => {
      try {
        const loaded = await fetchUserProfile(userId);
        if (!cancelled) {
          setProfile(loaded);
          setLoadState('ready');
          setEditing(false);
          setNotice(null);
          setSaveError('');
        }
      } catch (error) {
        if (!cancelled) {
          setLoadError(error instanceof Error ? error.message : 'Unable to load profile.');
          setLoadState('error');
        }
      }
    };

    void loadProfile();

    return () => {
      cancelled = true;
    };
  }, [userId]);

  async function handleSave(request: UserProfileUpdateRequest) {
    if (!profile) {
      return;
    }
    setSaving(true);
    setSaveError('');
    setNotice(null);

    try {
      const updated = await updateUserProfile(profile.userId, request);
      setProfile(updated);
      setEditing(false);
      setNotice({ title: 'Profile saved', message: 'Your changes were stored successfully.' });
    } catch (error) {
      const message = error instanceof ApiClientError || error instanceof Error
        ? error.message
        : 'Unable to save profile.';
      setSaveError(message);
    } finally {
      setSaving(false);
    }
  }

  // Derived freshness check: while a (re)load for the current userId is in
  // flight, previously fetched data belongs to another id and must not show.
  const isLoadingCurrentProfile =
    loadState === 'loading' || (profile !== null && profile.userId !== userId);

  if (isLoadingCurrentProfile) {
    return (
      <StatusNotice title="Loading profile" message="Fetching your profile details..." />
    );
  }

  if (loadState === 'error') {
    return (
      <StatusNotice title="Profile unavailable" message={loadError} tone="danger" />
    );
  }

  if (!profile) {
    return (
      <StatusNotice title="Profile unavailable" message="No profile data is available." tone="warning" />
    );
  }

  return (
    <div>
      <h1>My Profile</h1>

      {notice ? (
        <StatusNotice title={notice.title} message={notice.message} />
      ) : null}

      {saveError ? (
        <StatusNotice title="Could not save profile" message={saveError} tone="danger" />
      ) : null}

      {editing ? (
        <ProfileEditForm
          profile={profile}
          saving={saving}
          onSave={handleSave}
          onCancel={() => setEditing(false)}
        />
      ) : (
        <ProfileView profile={profile} onEdit={() => { setNotice(null); setEditing(true); }} />
      )}
    </div>
  );
}
