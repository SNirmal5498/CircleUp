import { useEffect, useState } from 'react';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { ApiClientError } from '../../shared/api/apiError';
import {
  PROFILE_REQUEST_TIMEOUT_MS,
  createUserProfile,
  fetchUserProfile,
  updateUserProfile,
} from './api/profileApi';
import { ProfileView } from './components/ProfileView';
import { ProfileEditForm } from './components/ProfileEditForm';
import type { UserProfile, UserProfileUpdateRequest } from './types';

interface ProfilePageProps {
  /**
   * Identifier of the profile to display (matches authenticated AuthUser.id).
   */
  userId: string;
  /**
   * Optional authenticated email used only to initialize a missing User Service
   * profile row when GET /api/users/{userId} returns 404 for an existing Auth user.
   */
  fallbackEmail?: string;
}

function deriveDisplayName(email: string): string {
  const trimmed = email.trim();
  const atIndex = trimmed.indexOf('@');
  const localPart = atIndex > 0 ? trimmed.substring(0, atIndex) : trimmed;
  const cleaned = localPart.replace(/[._-]+/g, ' ').trim();
  return cleaned.length > 0 ? cleaned : 'CircleUp Member';
}

type LoadState = 'loading' | 'ready' | 'error';

/**
 * Profile feature page: owns the loading/ready/error state machine, edit
 * toggle, save orchestration and user-facing notices. All HTTP concerns stay
 * inside profileApi.ts; rendering stays in ProfileView/ProfileEditForm.
 */
export function ProfilePage({ userId, fallbackEmail }: ProfilePageProps) {
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [loadState, setLoadState] = useState<LoadState>('loading');
  const [loadError, setLoadError] = useState<string>('');

  const [editing, setEditing] = useState(false);
  const [saving, setSaving] = useState(false);
  const [notice, setNotice] = useState<{ title: string; message: string } | null>(null);
  const [saveError, setSaveError] = useState<string>('');

  useEffect(() => {
    if (!userId || userId.trim().length === 0) {
      return;
    }

    let cancelled = false;
    const controller = new AbortController();
    let timedOut = false;

    const timeoutHandle = window.setTimeout(() => {
      timedOut = true;
      console.warn('[ProfilePage] profile load timed out', {
        timeoutMs: PROFILE_REQUEST_TIMEOUT_MS,
      });
      controller.abort();
      if (!cancelled) {
        setProfile(null);
        setLoadError('Profile request timed out. Please refresh or try again.');
        setLoadState('error');
      }
    }, PROFILE_REQUEST_TIMEOUT_MS);

    const finalizeError = (phase: string, error: unknown, fallbackMessage: string) => {
      const apiError = error instanceof ApiClientError ? error : null;
      console.warn('[ProfilePage] transition -> error', {
        phase,
        status: apiError?.status ?? 0,
        code: apiError?.code ?? 'UNKNOWN',
        timedOut,
      });
      if (!cancelled) {
        setProfile(null);
        setLoadError(
          timedOut
            ? 'Profile request timed out. Please refresh or try again.'
            : error instanceof Error && error.message.trim().length > 0
              ? error.message
              : fallbackMessage,
        );
        setLoadState('error');
      }
    };

    const loadProfile = async () => {
      setLoadState('loading');
      setLoadError('');
      console.info('[ProfilePage] transition -> loading (GET /api/users/{id})');
      try {
        const loaded = await fetchUserProfile(userId, controller.signal);
        if (cancelled) {
          return;
        }
        if (!loaded || typeof loaded.userId !== 'string') {
          console.warn('[ProfilePage] transition -> error (invalid GET payload)');
          setProfile(null);
          setLoadError('User Service returned an invalid profile response.');
          setLoadState('error');
          return;
        }
        if (loaded.userId !== userId) {
          console.warn('[ProfilePage] transition -> error (GET userId mismatch)');
          setProfile(null);
          setLoadError('User Service returned a profile with a mismatched user ID.');
          setLoadState('error');
          return;
        }
        console.info('[ProfilePage] transition -> ready (GET 200, idMatch=true)');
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
          console.info('[ProfilePage] GET returned 404 -> initializing via POST /api/users');
          try {
            const initialized = await createUserProfile(
              {
                userId,
                fullName: deriveDisplayName(fallbackEmail),
                email: fallbackEmail.trim(),
              },
              controller.signal,
            );
            if (cancelled) {
              return;
            }
            if (!initialized || typeof initialized.userId !== 'string') {
              console.warn('[ProfilePage] transition -> error (invalid POST payload)');
              setProfile(null);
              setLoadError('User Service returned an invalid response when creating the profile.');
              setLoadState('error');
              return;
            }
            if (initialized.userId !== userId) {
              console.warn('[ProfilePage] transition -> error (POST userId mismatch)');
              setProfile(null);
              setLoadError(
                'User Service did not preserve the authenticated user ID when creating the profile. Please restart User Service with the latest code.',
              );
              setLoadState('error');
              return;
            }
            console.info('[ProfilePage] transition -> ready (POST 201, idMatch=true)');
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
              console.info('[ProfilePage] POST returned 409 -> retrying GET /api/users/{id}');
              try {
                const refetched = await fetchUserProfile(userId, controller.signal);
                if (cancelled) {
                  return;
                }
                if (!refetched || refetched.userId !== userId) {
                  console.warn('[ProfilePage] transition -> error (retry GET userId mismatch)');
                  setProfile(null);
                  setLoadError('User Service returned a profile with a mismatched user ID.');
                  setLoadState('error');
                  return;
                }
                console.info('[ProfilePage] transition -> ready (retry GET 200, idMatch=true)');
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
                finalizeError('retry_get', refetchError instanceof ApiClientError && refetchError.status === 404 ? new Error(message) : refetchError, message);
                return;
              }
            }
            finalizeError('post_create', createError, 'Unable to initialize profile.');
            return;
          }
        }
        if (
          error instanceof ApiClientError &&
          error.status === 404 &&
          (!fallbackEmail || fallbackEmail.trim().length === 0)
        ) {
          finalizeError(
            'get_profile_no_email',
            new Error(
              'No profile exists yet for this account, and the current session has no email to initialize it. Please sign out and sign in again.',
            ),
            'No profile exists yet for this account.',
          );
          return;
        }
        finalizeError('get_profile', error, 'Unable to load profile.');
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
  }, [userId, fallbackEmail]);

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
      <StatusNotice title="Profile unavailable" message={loadError} tone="danger" />
    );
  }

  if (!profile || profile.userId !== userId) {
    return (
      <StatusNotice title="Profile unavailable" message="No matching profile data is available." tone="warning" />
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
