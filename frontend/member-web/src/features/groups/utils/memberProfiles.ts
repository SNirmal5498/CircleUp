import { useEffect, useState } from 'react';
import { fetchUserProfile } from '../../profile/api/profileApi';
import type { UserProfile } from '../../profile/types';

const profileCache = new Map<string, UserProfile | null>();
const inFlightRequests = new Map<string, Promise<UserProfile | null>>();

/** Clears cached member profiles (used by unit tests). */
export function clearMemberProfileCache(): void {
  profileCache.clear();
  inFlightRequests.clear();
}

/**
 * Formats a neutral, human-friendly fallback when a member's profile cannot be
 * loaded (e.g. `d7298c36-1300-477b-a264-8150dcaa7c28` -> `Member d7298c36`).
 */
export function formatMemberFallback(userId: string): string {
  const trimmed = userId.trim();
  const isUuidLike =
    trimmed.length > 12 &&
    /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-/.test(trimmed);
  const shortId = isUuidLike ? trimmed.slice(0, 8) : trimmed;
  return `Member ${shortId}`;
}

/**
 * Extracts 1–2 uppercase initials from a display name or email.
 * Returns null when no usable text is available.
 */
export function getMemberInitials(
  fullName?: string | null,
  email?: string | null,
): string | null {
  const name = fullName?.trim() ?? '';
  if (name.length > 0) {
    const parts = name.split(/\s+/).filter(Boolean);
    if (parts.length >= 2) {
      return `${parts[0].charAt(0)}${parts[parts.length - 1].charAt(0)}`.toUpperCase();
    }
    return parts[0].charAt(0).toUpperCase();
  }
  const mail = email?.trim() ?? '';
  if (mail.length > 0) {
    return mail.charAt(0).toUpperCase();
  }
  return null;
}

async function resolveProfile(userId: string): Promise<UserProfile | null> {
  if (profileCache.has(userId)) {
    return profileCache.get(userId) ?? null;
  }

  const existing = inFlightRequests.get(userId);
  if (existing) {
    return existing;
  }

  const request = fetchUserProfile(userId)
    .then((profile) => {
      const normalized = profile && profile.userId ? profile : null;
      profileCache.set(userId, normalized);
      return normalized;
    })
    .catch(() => {
      // Cache failed lookups as null for this session so we don't retry-loop on 404/error.
      profileCache.set(userId, null);
      return null;
    })
    .finally(() => {
      inFlightRequests.delete(userId);
    });

  inFlightRequests.set(userId, request);
  return request;
}

/**
 * Resolves unique member UUIDs to User Service profiles via GET /api/users/{userId}
 * with in-memory caching and in-flight request deduplication.
 */
export function useMemberProfiles(userIds: string[]): {
  profiles: Record<string, UserProfile | null>;
  loading: boolean;
} {
  const uniqueIds = Array.from(new Set(userIds.filter((id) => id.trim().length > 0)));
  const key = uniqueIds.join('|');
  const [, setVersion] = useState(0);

  const missingIds = uniqueIds.filter((id) => !profileCache.has(id));
  const loading = missingIds.length > 0;

  useEffect(() => {
    const ids = key.length > 0 ? key.split('|') : [];
    const unresolved = ids.filter((id) => !profileCache.has(id));
    if (unresolved.length === 0) {
      return;
    }

    let cancelled = false;
    void Promise.all(unresolved.map((id) => resolveProfile(id))).then(() => {
      if (!cancelled) {
        setVersion((v) => v + 1);
      }
    });

    return () => {
      cancelled = true;
    };
  }, [key]);

  const profiles: Record<string, UserProfile | null> = {};
  for (const id of uniqueIds) {
    profiles[id] = profileCache.get(id) ?? null;
  }

  return { profiles, loading };
}
