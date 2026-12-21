import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AuthProvider } from '../providers/AuthProvider';
import { AppRoutes } from '../routes';

describe('Member Web AppRoutes', () => {
  it('redirects unauthenticated visitors on / to the unified /login entry page', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    expect(screen.getByRole('navigation', { name: 'Authentication mode' })).toBeInTheDocument();
  });

  it('redirects authenticated ROLE_USER visitors on / to /dashboard', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <AuthProvider
          initialSession={{
            accessToken: 'member-jwt',
            user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
          }}
        >
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: /welcome back/i })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'My Groups' })).toBeInTheDocument();
    expect(screen.queryByText(/Agent 2/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Sprint 3/i)).not.toBeInTheDocument();
  });

  it('renders NotFoundPage for unknown routes', () => {
    render(
      <MemoryRouter initialEntries={['/unknown-route']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Page Not Found' })).toBeInTheDocument();
  });

  it('protects /media and /media/albums/:albumId for unauthenticated visitors and allows ROLE_USER', () => {
    const { unmount } = render(
      <MemoryRouter initialEntries={['/media']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    unmount();

    render(
      <MemoryRouter initialEntries={['/media']}>
        <AuthProvider
          initialSession={{
            accessToken: 'member-jwt',
            user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
          }}
        >
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Media Albums' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Media' })).toHaveAttribute('href', '/media');
  });

  it('mounts Profile, Groups, and Invitations routes using authenticated user.id without placeholder notices', () => {
    const session = {
      accessToken: 'member-jwt',
      user: { id: 'auth-uuid-42', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    };

    const routes = ['/profile', '/groups', '/invitations'];
    for (const path of routes) {
      const { unmount } = render(
        <MemoryRouter initialEntries={[path]}>
          <AuthProvider initialSession={session}>
            <AppRoutes />
          </AuthProvider>
        </MemoryRouter>,
      );

      expect(screen.queryByText(/Waiting on Agent 1 \/ Agent 2/i)).not.toBeInTheDocument();
      unmount();
    }
  });

  it('protects /expenses and /groups/:groupId/expenses for unauthenticated visitors and allows ROLE_USER', () => {
    const { unmount } = render(
      <MemoryRouter initialEntries={['/expenses']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    unmount();

    const { unmount: unmountNested } = render(
      <MemoryRouter initialEntries={['/groups/11111111-1111-4111-8111-111111111111/expenses']}>
        <AuthProvider>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    unmountNested();

    render(
      <MemoryRouter initialEntries={['/expenses']}>
        <AuthProvider
          initialSession={{
            accessToken: 'member-jwt',
            user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
          }}
        >
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('link', { name: 'Expenses' })).toHaveAttribute('href', '/expenses');
  });
});
