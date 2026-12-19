import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AdminAuthProvider } from '../../../app/providers/AdminAuthProvider';
import { AdminRoutes } from '../../../app/routes';

describe('Admin Dashboard (Platform Overview)', () => {
  function renderAuthenticatedDashboard() {
    return render(
      <MemoryRouter initialEntries={['/dashboard']}>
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
  }

  it('renders Platform Overview hero with admin session details and ROLE_ADMIN badge', () => {
    renderAuthenticatedDashboard();

    expect(screen.getByRole('heading', { name: 'Platform Overview' })).toBeInTheDocument();
    expect(
      screen.getByText(
        "Monitor CircleUp's platform activity and administration status from one place.",
      ),
    ).toBeInTheDocument();
    expect(screen.getAllByText('admin@circleup.test').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('Active ROLE_ADMIN')).toBeInTheDocument();
  });

  it('renders honest unavailable states for all four platform statistic cards', () => {
    renderAuthenticatedDashboard();

    expect(screen.getByText('Total Registered Members')).toBeInTheDocument();
    expect(screen.getByText('Active Groups')).toBeInTheDocument();
    expect(screen.getByText('Upcoming Events')).toBeInTheDocument();
    expect(screen.getByText('Pending Moderation Reports')).toBeInTheDocument();

    expect(screen.getAllByText('Not Connected')).toHaveLength(4);
    expect(screen.getAllByText('Awaiting Service Integration')).toHaveLength(4);
  });

  it('renders Platform Services without fabricating healthy statuses', () => {
    renderAuthenticatedDashboard();

    expect(screen.getByText('Auth Service')).toBeInTheDocument();
    expect(screen.getByText('Member Web')).toBeInTheDocument();
    expect(screen.getByText('Admin Portal')).toBeInTheDocument();
    expect(screen.getByText('PostgreSQL')).toBeInTheDocument();
    expect(screen.getByText('Redis')).toBeInTheDocument();

    expect(screen.getAllByText('Status unavailable')).toHaveLength(5);
  });

  it('links only Admin Console and shows empty state for Recent Admin Activity', () => {
    renderAuthenticatedDashboard();

    const consoleLink = screen.getByRole('link', { name: /Admin Console.*Open/i });
    expect(consoleLink).toHaveAttribute('href', '/console');

    expect(screen.getByText('User Management')).toBeInTheDocument();
    expect(screen.getAllByText('Coming Soon')).toHaveLength(3);
    expect(screen.getByText('No admin activity records available yet.')).toBeInTheDocument();
  });
});
