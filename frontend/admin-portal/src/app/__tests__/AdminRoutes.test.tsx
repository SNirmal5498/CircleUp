import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import * as portalRedirect from '../../features/auth/utils/portalRedirect';
import { AdminAuthProvider } from '../providers/AdminAuthProvider';
import { AdminRoutes } from '../routes';

describe('Admin Portal AdminRoutes', () => {
  it('redirects unauthenticated visitors on / to central login without sidebar or header', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    render(
      <MemoryRouter initialEntries={['/']}>
        <AdminAuthProvider>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.buildCentralLoginUrl('/console'));
    });
    expect(screen.queryByRole('complementary', { name: 'Admin navigation' })).not.toBeInTheDocument();
    expect(screen.queryByText('CircleUp Admin Portal')).not.toBeInTheDocument();
    redirectSpy.mockRestore();
  });

  it('redirects unauthenticated visitors on /dashboard to central login with next=/dashboard', async () => {
    const redirectSpy = vi
      .spyOn(portalRedirect, 'redirectToMainLogin')
      .mockImplementation(() => undefined);

    render(
      <MemoryRouter initialEntries={['/dashboard']}>
        <AdminAuthProvider>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(portalRedirect.buildCentralLoginUrl('/dashboard'));
    });
    expect(screen.queryByRole('complementary', { name: 'Admin navigation' })).not.toBeInTheDocument();
    redirectSpy.mockRestore();
  });

  it('redirects authenticated ROLE_ADMIN visitors on / to /console', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <AdminAuthProvider
          initialSession={{
            accessToken: 'admin-jwt',
            user: { id: 'admin-1', email: 'admin@circleup.test', roles: ['ROLE_ADMIN'] },
          }}
        >
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Admin Console' })).toBeInTheDocument();
  });

  it('renders AdminNotFoundPage for unknown routes', () => {
    render(
      <MemoryRouter initialEntries={['/unknown-admin-route']}>
        <AdminAuthProvider>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Page Not Found' })).toBeInTheDocument();
  });
});
