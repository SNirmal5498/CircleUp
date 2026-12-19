import type { Role } from '../../../shared/types/auth';

export const ADMIN_PORTAL_URL =
  import.meta.env.VITE_ADMIN_PORTAL_URL || 'http://localhost:5174/console';

export const MEMBER_HOME_PATH = '/dashboard';

export function isAdminRole(roles: readonly Role[] | undefined | null): boolean {
  return Array.isArray(roles) && roles.includes('ROLE_ADMIN');
}

function isSafeRelativePath(path: string | undefined | null): path is string {
  return Boolean(
    path &&
      path.startsWith('/') &&
      !path.startsWith('//') &&
      path !== '/' &&
      path !== '/login' &&
      path !== '/register' &&
      path !== '/unauthorized',
  );
}

export function resolveAdminPortalTarget(nextPath?: string | null): string {
  if (!isSafeRelativePath(nextPath)) {
    return ADMIN_PORTAL_URL;
  }
  try {
    const base = new URL(ADMIN_PORTAL_URL);
    return new URL(nextPath, base.origin).toString();
  } catch {
    return ADMIN_PORTAL_URL;
  }
}

export function redirectToAdminPortal(targetUrl = ADMIN_PORTAL_URL): void {
  if (typeof window !== 'undefined' && typeof window.location?.assign === 'function') {
    window.location.assign(targetUrl);
  }
}

export function resolveMemberPostAuthDestination(
  roles: readonly Role[] | undefined | null,
  requestedPath: string | undefined,
  nextQueryParam?: string | null,
): { type: 'admin'; url: string } | { type: 'member'; path: string } {
  if (isAdminRole(roles)) {
    return { type: 'admin', url: resolveAdminPortalTarget(nextQueryParam) };
  }

  if (isSafeRelativePath(requestedPath)) {
    return { type: 'member', path: requestedPath };
  }

  return { type: 'member', path: MEMBER_HOME_PATH };
}
