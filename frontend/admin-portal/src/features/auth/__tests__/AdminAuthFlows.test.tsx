import { act, render, screen, waitFor, fireEvent } from '@testing-library/react';
import type { AxiosAdapter } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AdminAuthProvider } from '../../../app/providers/AdminAuthProvider';
import { AdminRoutes } from '../../../app/routes';
import { ApiClientError } from '../../../shared/api/apiError';
import { httpClient } from '../../../shared/api/httpClient';
import { adminTokenStorage } from '../../../shared/auth/tokenStorage';
import { adminAuthApi } from '../api/adminAuthApi';
import * as portalRedirect from '../utils/portalRedirect';

vi.mock('../api/adminAuthApi', () => ({
  adminAuthApi: {
    login: vi.fn(),
    refresh: vi.fn(),
    logout: vi.fn(),
    getCurrentUser: vi.fn(),
  },
}));

const mockedAdminAuthApi = vi.mocked(adminAuthApi);

function renderAdminApp(
  initialEntries: string[],
  initialSession?: { accessToken: string; user: { id: string; email: string; roles: string[] } },
) {
  return render(
    <MemoryRouter initialEntries={initialEntries}>
      <AdminAuthProvider initialSession={initialSession}>
        <AdminRoutes />
      </AdminAuthProvider>
    </MemoryRouter>,
  );
}

describe('Admin Portal central auth flows', () => {
  const originalAdapter = httpClient.defaults.adapter;

  beforeEach(() => {
    vi.clearAllMocks();
    adminTokenStorage.clearAccessToken();
    mockedAdminAuthApi.refresh.mockRejectedValue(
      new ApiClientError({ status: 401, code: 'INVALID_REFRESH_TOKEN', message: 'Expired' }),
    );
    mockedAdminAuthApi.logout.mockResolvedValue(undefined);
  });

  afterEach(() => {
    httpClient.defaults.adapter = originalAdapter;
  });

  it('redirects unauthenticated /console access to central CircleUp login URL', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    renderAdminApp(['/console']);

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.buildCentralLoginUrl('/console'));
    });
    expect(screen.queryByRole('complementary', { name: 'Admin navigation' })).not.toBeInTheDocument();
    redirectSpy.mockRestore();
  });

  it('restores ROLE_ADMIN session via bootstrapSession refresh into /console', async () => {
    mockedAdminAuthApi.refresh.mockResolvedValue({
      accessToken: 'admin-jwt-restored',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: { id: 'admin-1', email: 'admin@circleup.test', roles: ['ROLE_ADMIN'] },
    });

    render(
      <MemoryRouter initialEntries={['/console']}>
        <AdminAuthProvider bootstrapSession>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Admin Console' })).toBeInTheDocument();
    });
    expect(adminTokenStorage.getAccessToken()).toBe('admin-jwt-restored');
    expect(screen.getByText('admin@circleup.test')).toBeInTheDocument();
    expect(screen.getAllByText('ROLE_ADMIN').length).toBeGreaterThanOrEqual(1);
  });

  it('rejects ROLE_USER session restored via bootstrapSession refresh, revokes cookie, and redirects to central login', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    mockedAdminAuthApi.refresh.mockResolvedValue({
      accessToken: 'member-jwt-from-cookie',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    });

    render(
      <MemoryRouter initialEntries={['/console']}>
        <AdminAuthProvider bootstrapSession>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(mockedAdminAuthApi.logout).toHaveBeenCalledTimes(1);
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.buildCentralLoginUrl('/console'));
    });
    expect(adminTokenStorage.getAccessToken()).toBeNull();
    expect(screen.queryByRole('heading', { name: 'Admin Console' })).not.toBeInTheDocument();
    redirectSpy.mockRestore();
  });

  it('clears AdminAuthProvider state and redirects to central login on protected 401', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    const adapter: AxiosAdapter = async (config) => {
      throw {
        isAxiosError: true,
        config,
        message: 'Unauthorized',
        response: {
          status: 401,
          statusText: 'Unauthorized',
          headers: {},
          config,
          data: { status: 401, code: 'TOKEN_EXPIRED', message: 'Token expired.' },
        },
      };
    };
    httpClient.defaults.adapter = adapter;

    renderAdminApp(['/console'], {
      accessToken: 'expired-admin-jwt',
      user: { id: 'admin-1', email: 'admin@circleup.test', roles: ['ROLE_ADMIN'] },
    });

    expect(screen.getByRole('heading', { name: 'Admin Console' })).toBeInTheDocument();

    await act(async () => {
      await expect(httpClient.get('/admin/protected')).rejects.toMatchObject({ status: 401 });
    });

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.buildCentralLoginUrl('/console'));
    });
    expect(adminTokenStorage.getAccessToken()).toBeNull();
    redirectSpy.mockRestore();
  });

  it('signs out via API, clears session, hides admin layout, and redirects to central login', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    renderAdminApp(['/console'], {
      accessToken: 'active-admin-jwt',
      user: { id: 'admin-1', email: 'admin@circleup.test', roles: ['ROLE_ADMIN'] },
    });

    fireEvent.click(screen.getByRole('button', { name: 'Sign Out' }));

    await waitFor(() => {
      expect(mockedAdminAuthApi.logout).toHaveBeenCalledTimes(1);
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.MAIN_LOGIN_URL);
    });
    expect(screen.queryByRole('complementary', { name: 'Admin navigation' })).not.toBeInTheDocument();
    expect(adminTokenStorage.getAccessToken()).toBeNull();
    redirectSpy.mockRestore();
  });
});
