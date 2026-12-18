/**
 * Abstraction over client-side access token storage for Admin Portal.
 * Concrete persistence remains swappable until backend authentication and refresh contracts are agreed.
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

export const adminTokenStorage: TokenStorage = createInMemoryTokenStorage();
