import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AdminAuthProvider } from '../../providers/AdminAuthProvider';
import { AdminProtectedRoute } from '../AdminProtectedRoute';

describe('AdminProtectedRoute', () => {
  it('redirects unauthenticated users to /unauthorized', () => {
    render(
      <MemoryRouter initialEntries={['/console']}>
        <AdminAuthProvider>
          <Routes>
            <Route path="/unauthorized" element={<div>Admin Unauthorized View</div>} />
            <Route element={<AdminProtectedRoute />}>
              <Route path="/console" element={<div>Admin Console Content</div>} />
            </Route>
          </Routes>
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Admin Unauthorized View')).toBeInTheDocument();
    expect(screen.queryByText('Admin Console Content')).not.toBeInTheDocument();
  });

  it('redirects authenticated non-admin users (missing ROLE_ADMIN) to /unauthorized', () => {
    render(
      <MemoryRouter initialEntries={['/console']}>
        <AdminAuthProvider
          initialSession={{
            user: { id: 'u-1', email: 'member@circleup.local', roles: ['ROLE_USER'] },
            accessToken: 'member-token',
          }}
        >
          <Routes>
            <Route path="/unauthorized" element={<div>Admin Unauthorized View</div>} />
            <Route element={<AdminProtectedRoute />}>
              <Route path="/console" element={<div>Admin Console Content</div>} />
            </Route>
          </Routes>
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Admin Unauthorized View')).toBeInTheDocument();
    expect(screen.queryByText('Admin Console Content')).not.toBeInTheDocument();
  });

  it('renders protected admin route when authenticated with ROLE_ADMIN', () => {
    render(
      <MemoryRouter initialEntries={['/console']}>
        <AdminAuthProvider
          initialSession={{
            user: { id: 'admin-1', email: 'admin@circleup.local', roles: ['ROLE_ADMIN'] },
            accessToken: 'admin-token',
          }}
        >
          <Routes>
            <Route path="/unauthorized" element={<div>Admin Unauthorized View</div>} />
            <Route element={<AdminProtectedRoute />}>
              <Route path="/console" element={<div>Admin Console Content</div>} />
            </Route>
          </Routes>
        </AdminAuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Admin Console Content')).toBeInTheDocument();
  });
});
