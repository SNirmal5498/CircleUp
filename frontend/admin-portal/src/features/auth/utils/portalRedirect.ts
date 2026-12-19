export const MAIN_LOGIN_URL =
  import.meta.env.VITE_MAIN_LOGIN_URL || 'http://localhost:5173/login';

export function buildCentralLoginUrl(nextPath?: string): string {
  const safeNext =
    nextPath &&
    nextPath.startsWith('/') &&
    !nextPath.startsWith('//') &&
    nextPath !== '/' &&
    nextPath !== '/login' &&
    nextPath !== '/unauthorized'
      ? nextPath
      : undefined;

  if (!safeNext) {
    return MAIN_LOGIN_URL;
  }

  try {
    const url = new URL(MAIN_LOGIN_URL);
    url.searchParams.set('next', safeNext);
    return url.toString();
  } catch {
    return `${MAIN_LOGIN_URL}?next=${encodeURIComponent(safeNext)}`;
  }
}

export function redirectToMainLogin(targetUrl = MAIN_LOGIN_URL): void {
  if (typeof window !== 'undefined' && typeof window.location?.replace === 'function') {
    window.location.replace(targetUrl);
  }
}
