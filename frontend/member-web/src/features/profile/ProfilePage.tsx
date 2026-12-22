import { useEffect, useState } from 'react';
import { ApiClientError } from '../../shared/api/apiError';
import { PageHeader } from '../../shared/components/PageHeader';
import { StatusNotice } from '../../shared/components/StatusNotice';
import {
  PROFILE_REQUEST_TIMEOUT_MS,
  createUserProfile,
  fetchCurrentUserProfile,
  updateUserProfile,
} from './api/profileApi';
import { ChangePasswordCard } from './components/ChangePasswordCard';
import { EmailVerificationNotice } from './components/EmailVerificationNotice';
import { ProfileEditForm } from './components/ProfileEditForm';
import { ProfileView } from './components/ProfileView';
import type { UserProfile, UserProfileUpdateRequest } from './types';

interface ProfilePageProps {
  /**
   * Identifier of the authenticated user (matches AuthUser.id / JWT sub).
   */
  userId: string;
  /**
   * Optional authenticated email used only to initialize a missing User Service
   * profile row when GET /api/users/me returns 404 for an existing Auth user.
   */
  fallbackEmail?: string;
}

function sameUserId(a: string, b: string): boolean {
  return a.trim().toLowerCase() === b.trim().toLowerCase();
}

function deriveDisplayName(email: string): string {
  const trimmed = email.trim();
  const atIndex = trimmed.indexOf('@');
  const localPart = atIndex > 0 ? trimmed.substring(0, atIndex) : trimmed;
  const cleaned = localPart.replace(/[._-]+/g, ' ').trim();
  return cleaned.length > 0 ? cleaned : 'CircleUp Member';
}

function formatProfileError(error: unknown, fallbackMessage: string): string {
  if (error instanceof ApiClientError) {
    if (error.status === 401) {
      return 'Your session has expired or is invalid. Please sign in again.';
    }
    if (error.status === 403) {
      return 'You do not have permission to perform this action.';
    }
    if (error.status === 503) {
      return 'Authentication verification is temporarily unavailable. Please try again shortly.';
    }
    if (error.message.trim().length > 0) {
      return error.message;
    }
  }
  if (error instanceof Error && error.message.trim().length > 0) {
    return error.message;
  }
  return fallbackMessage;
}

type LoadState = 'loading' | 'ready' | 'error';

/**
 * Profile feature page: owns the loading/ready/error state machine, edit
 * toggle, save orchestration and user-facing notices. Uses GET /api/users/me
 * and POST /api/users so identity always comes from the verified JWT subject.
 */
export function ProfilePage({ userId, fallbackEmail }: ProfilePageProps) {
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [loadState, setLoadState] = useState<LoadState>('loading');
  const [loadError, setLoadError] = useState<string>('');
  const [reloadTick, setReloadTick] = useState(0);

  const [editing, setEditing] = useState(false);
  const [showChangePassword, setShowChangePassword] = useState(false);
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState<{ title: string; message: string } | null>(null);
  const [toastMessage, setToastMessage] = useState<string | null>(null);
  const [saveError, setSaveError] = useState<string>('');

  useEffect(() => {
    if (!toastMessage) return;
    const timer = window.setTimeout(() => setToastMessage(null), 3500);
    return () => window.clearTimeout(timer);
  }, [toastMessage]);

  useEffect(() => {
    if (!userId || userId.trim().length === 0) {
      return;
    }

    let cancelled = false;
    const controller = new AbortController();
    let timedOut = false;

    const timeoutHandle = window.setTimeout(() => {
      timedOut = true;
      controller.abort();
      if (!cancelled) {
        setProfile(null);
        setLoadError('Profile request timed out. Please refresh or try again.');
        setLoadState('error');
      }
    }, PROFILE_REQUEST_TIMEOUT_MS);

    const finalizeError = (error: unknown, fallbackMessage: string) => {
      if (!cancelled) {
        setProfile(null);
        setLoadError(
          timedOut
            ? 'Profile request timed out. Please refresh or try again.'
            : formatProfileError(error, fallbackMessage),
        );
        setLoadState('error');
      }
    };

    const loadProfile = async () => {
      setLoadState('loading');
      setLoadError('');
      try {
        const loaded = await fetchCurrentUserProfile(controller.signal);
        if (cancelled) {
          return;
        }
        if (!loaded || typeof loaded.userId !== 'string') {
          setProfile(null);
          setLoadError('User Service returned an invalid profile response.');
          setLoadState('error');
          return;
        }
        if (!sameUserId(loaded.userId, userId)) {
          setProfile(null);
          setLoadError('User Service returned a profile with a mismatched user ID.');
          setLoadState('error');
          return;
        }
        setProfile(loaded);
        setLoadState('ready');
        setEditing(false);
        setNotice(null);
        setSaveError('');
      } catch (error) {
        if (cancelled) {
          return;
        }
        if (
          error instanceof ApiClientError &&
          error.status === 404 &&
          fallbackEmail &&
          fallbackEmail.trim().length > 0
        ) {
          try {
            const initialized = await createUserProfile(
              {
                fullName: deriveDisplayName(fallbackEmail),
                email: fallbackEmail.trim(),
              },
              controller.signal,
            );
            if (cancelled) {
              return;
            }
            if (!initialized || typeof initialized.userId !== 'string') {
              setProfile(null);
              setLoadError('User Service returned an invalid response when creating the profile.');
              setLoadState('error');
              return;
            }
            if (!sameUserId(initialized.userId, userId)) {
              setProfile(null);
              setLoadError(
                'User Service did not preserve the authenticated user ID when creating the profile.',
              );
              setLoadState('error');
              return;
            }
            setProfile(initialized);
            setLoadState('ready');
            setEditing(false);
            setNotice({
              title: 'Profile created',
              message: 'Your profile has been initialized. You can edit your details anytime.',
            });
            setSaveError('');
            return;
          } catch (createError) {
            if (cancelled) {
              return;
            }
            if (createError instanceof ApiClientError && createError.status === 409) {
              try {
                const refetched = await fetchCurrentUserProfile(controller.signal);
                if (cancelled) {
                  return;
                }
                if (!refetched || !sameUserId(refetched.userId, userId)) {
                  setProfile(null);
                  setLoadError('User Service returned a profile with a mismatched user ID.');
                  setLoadState('error');
                  return;
                }
                setProfile(refetched);
                setLoadState('ready');
                setEditing(false);
                setNotice(null);
                setSaveError('');
                return;
              } catch (refetchError) {
                const message =
                  createError.message && createError.message.trim().length > 0
                    ? `${createError.message} An existing profile row for this email uses a different user ID.`
                    : 'A profile with this email already exists for a different user ID.';
                finalizeError(
                  refetchError instanceof ApiClientError && refetchError.status === 404
                    ? new Error(message)
                    : refetchError,
                  message,
                );
                return;
              }
            }
            finalizeError(createError, 'Unable to initialize profile.');
            return;
          }
        }
        if (
          error instanceof ApiClientError &&
          error.status === 404 &&
          (!fallbackEmail || fallbackEmail.trim().length === 0)
        ) {
          finalizeError(
            new Error(
              'No profile exists yet for this account, and the current session has no email to initialize it. Please sign out and sign in again.',
            ),
            'No profile exists yet for this account.',
          );
          return;
        }
        finalizeError(error, 'Unable to load profile.');
      } finally {
        window.clearTimeout(timeoutHandle);
      }
    };

    void loadProfile();

    return () => {
      cancelled = true;
      window.clearTimeout(timeoutHandle);
      controller.abort();
    };
  }, [userId, fallbackEmail, reloadTick]);

  async function handleSave(request: UserProfileUpdateRequest) {
    if (!profile) {
      return;
    }
    if (Object.keys(request).length === 0) {
      setEditing(false);
      setSaveError('');
      setNotice(null);
      setToastMessage('No changes made');
      return;
    }

    setSaving(true);
    setSaveError('');
    setNotice(null);

    try {
      const updated = await updateUserProfile(profile.userId, request);
      setProfile(updated);
      setEditing(false);
      setToastMessage('Profile saved');
    } catch (error) {
      setSaveError(formatProfileError(error, 'Unable to save profile.'));
    } finally {
      setSaving(false);
    }
  }

  function handleRetry() {
    setReloadTick((tick) => tick + 1);
  }

  if (!userId || userId.trim().length === 0) {
    return (
      <StatusNotice
        title="Profile unavailable"
        message="Authenticated user ID is missing."
        tone="danger"
      />
    );
  }

  if (loadState === 'loading') {
    return (
      <StatusNotice title="Loading profile" message="Fetching your profile details..." />
    );
  }

  if (loadState === 'error') {
    return (
      <div>
        <PageHeader title="My Profile" subtitle="Manage your CircleUp member profile." />
        <StatusNotice title="Profile unavailable" message={loadError} tone="danger" />
        <div style={{ marginTop: '0.75rem' }}>
          <button type="button" className="cu-btn" onClick={handleRetry}>
            Try again
          </button>
        </div>
      </div>
    );
  }

  if (!profile || !sameUserId(profile.userId, userId)) {
    return (
      <StatusNotice
        title="Profile unavailable"
        message="No matching profile data is available."
        tone="warning"
      />
    );
  }

  return (
    <div>
      <PageHeader title="My Profile" subtitle="Manage your CircleUp member profile." />

      <EmailVerificationNotice email={profile.email} />

      {notice ? (
        <StatusNotice title={notice.title} message={notice.message} />
      ) : null}

      {toastMessage ? (
        <div className="cu-toast" role="status" aria-live="polite">
          {toastMessage}
        </div>
      ) : null}

      {saveError ? (
        <StatusNotice title="Could not save profile" message={saveError} tone="danger" />
      ) : null}

      {editing ? (
        <ProfileEditForm
          profile={profile}
          saving={saving}
          onSave={handleSave}
          onCancel={() => {
            setSaveError('');
            setEditing(false);
          }}
        />
      ) : (
        <ProfileView
          profile={profile}
          onEdit={() => {
            setNotice(null);
            setSaveError('');
            setShowChangePassword(false);
            setEditing(true);
          }}
          onChangePassword={() => {
            setNotice(null);
            setSaveError('');
            setShowChangePassword((open) => !open);
          }}
        />
      )}

      {showChangePassword ? (
        <div
          id="profile-security-section"
          role="dialog"
          aria-modal="true"
          aria-label="Change Password"
          onClick={(event) => {
            if (event.target === event.currentTarget) {
              setShowChangePassword(false);
            }
          }}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1000,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '1rem',
            backgroundColor: 'rgba(15, 23, 42, 0.45)',
            backdropFilter: 'blur(2px)',
          }}
        >
          <div style={{ width: '100%', maxWidth: '460px' }}>
            <ChangePasswordCard onClose={() => setShowChangePassword(false)} />
          </div>
        </div>
      ) : null}
    </div>
  );
}
