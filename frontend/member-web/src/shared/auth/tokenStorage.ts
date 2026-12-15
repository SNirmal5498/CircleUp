/**
 * Abstraction over client-side access token storage.
 * Concrete persistence strategy (in-memory vs. cookie-backed refresh) remains swappable
 * until the backend authentication and refresh contract is finalized.
 */
export interface TokenStorage {
  getAccessToken: () => string | null;
  setAccessToken: (token: string) => void;
  clearAccessToken: () => void;
}

export function createInMemoryTokenStorage(): TokenStorage {
  let accessToken: string | null = null;

  return {
    getAccessToken: () => accessToken,
    setAccessToken: (token: string) => {
      accessToken = token;
    },
    clearAccessToken: () => {
      accessToken = null;
    },
  };
}

export const tokenStorage: TokenStorage = createInMemoryTokenStorage();
