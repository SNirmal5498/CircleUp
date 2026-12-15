import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AdminAuthProvider } from '../providers/AdminAuthProvider';
import { AdminRoutes } from '../routes';

describe('Admin Portal AdminRoutes', () => {
  it('renders the placeholder admin dashboard on /', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <AdminAuthProvider>
          <AdminRoutes />
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'CircleUp Admin Dashboard' })).toBeInTheDocument();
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
