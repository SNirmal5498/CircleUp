import { useEffect, useState } from 'react';
import { fetchUsersBatch } from '../../profile/api/profileApi';
import type { UserProfile } from '../../profile/types';

export interface MemberProfileInfo {
  userId: string;
  fullName: string;
  email: string;
  profileImage?: string | null;
}

const profileCache = new Map<string, MemberProfileInfo | null>();
const inFlightBatchIds = new Set<string>();
let inFlightBatchPromise: Promise<void> | null = null;

/** Clears cached member profiles (used by unit tests). */
export function clearMemberProfileCache(): void {
  profileCache.clear();
  inFlightBatchIds.clear();
  inFlightBatchPromise = null;
}

/**
 * Formats a member's display name, disambiguating duplicate names with email:
 * `Nirmal` when unique, `Nirmal (nirmal@gmail.com)` when duplicated.
 */
export function formatMemberDisplayName(
  userId: string,
  profiles: Record<string, MemberProfileInfo | UserProfile | null | undefined>,
): string {
  const profile = profiles[userId];
  const name = profile?.fullName?.trim() ?? '';
  const email = profile?.email?.trim() ?? '';
  if (!name) {
    return email || formatMemberFallback(userId);
  }
  const lower = name.toLowerCase();
  const duplicateCount = Object.values(profiles).filter(
    (entry) => entry?.fullName?.trim().toLowerCase() === lower,
  ).length;
  if (duplicateCount > 1 && email) {
    return `${name} (${email})`;
  }
  return name;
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

async function resolveProfilesBatch(userIds: string[]): Promise<void> {
  const unresolved = userIds.filter(
    (id) => !profileCache.has(id) && !inFlightBatchIds.has(id),
  );
  if (unresolved.length === 0) {
    if (inFlightBatchPromise) {
      await inFlightBatchPromise;
    }
    return;
  }

  for (const id of unresolved) {
    inFlightBatchIds.add(id);
  }

  const batchPromise = fetchUsersBatch(unresolved)
    .then((results) => {
      const foundIds = new Set<string>();
      for (const user of results) {
        if (user && user.userId) {
          profileCache.set(user.userId, user);
          foundIds.add(user.userId);
        }
      }
      for (const id of unresolved) {
        if (!foundIds.has(id)) {
          profileCache.set(id, null);
        }
      }
    })
    .catch(() => {
      for (const id of unresolved) {
        profileCache.set(id, null);
      }
    })
    .finally(() => {
      for (const id of unresolved) {
        inFlightBatchIds.delete(id);
      }
      if (inFlightBatchPromise === batchPromise) {
        inFlightBatchPromise = null;
      }
    });

  inFlightBatchPromise = batchPromise;
  await batchPromise;
}

/**
 * Resolves unique member UUIDs to User Service profiles via batched POST /api/users/batch
 * with in-memory caching and deduplication (zero N+1 requests).
 */
export function useMemberProfiles(userIds: string[]): {
  profiles: Record<string, MemberProfileInfo | null>;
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
    void resolveProfilesBatch(unresolved).then(() => {
      if (!cancelled) {
        setVersion((v) => v + 1);
      }
    });

    return () => {
      cancelled = true;
    };
  }, [key]);

  const profiles: Record<string, MemberProfileInfo | null> = {};
  for (const id of uniqueIds) {
    profiles[id] = profileCache.get(id) ?? null;
  }

  return { profiles, loading };
}
