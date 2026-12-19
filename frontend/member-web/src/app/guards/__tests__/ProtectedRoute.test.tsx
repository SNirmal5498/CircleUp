import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { describe, expect, it } from 'vitest';
import { AuthProvider } from '../../providers/AuthProvider';
import { ProtectedRoute } from '../ProtectedRoute';

describe('ProtectedRoute', () => {
  it('redirects unauthenticated users to /login', () => {
    render(
      <MemoryRouter initialEntries={['/workspace']}>
        <AuthProvider>
          <Routes>
            <Route path="/login" element={<div>Login View</div>} />
            <Route path="/unauthorized" element={<div>Unauthorized View</div>} />
            <Route element={<ProtectedRoute />}>
              <Route path="/workspace" element={<div>Protected Content</div>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Login View')).toBeInTheDocument();
    expect(screen.queryByText('Protected Content')).not.toBeInTheDocument();
  });

  it('renders protected child route when authenticated', () => {
    render(
      <MemoryRouter initialEntries={['/workspace']}>
        <AuthProvider
          initialSession={{
            user: { id: 'u-1', email: 'member@circleup.local', roles: ['ROLE_USER'] },
            accessToken: 'test-token',
          }}
        >
          <Routes>
            <Route path="/unauthorized" element={<div>Unauthorized View</div>} />
            <Route element={<ProtectedRoute requiredRoles={['ROLE_USER']} />}>
              <Route path="/workspace" element={<div>Protected Content</div>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Protected Content')).toBeInTheDocument();
  });

  it('redirects authenticated users lacking a required role', () => {
    render(
      <MemoryRouter initialEntries={['/admin-only']}>
        <AuthProvider
          initialSession={{
            user: { id: 'u-1', email: 'member@circleup.local', roles: ['ROLE_USER'] },
            accessToken: 'test-token',
          }}
        >
          <Routes>
            <Route path="/unauthorized" element={<div>Unauthorized View</div>} />
            <Route element={<ProtectedRoute requiredRoles={['ROLE_ADMIN']} />}>
              <Route path="/admin-only" element={<div>Admin Content</div>} />
            </Route>
          </Routes>
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(screen.getByText('Unauthorized View')).toBeInTheDocument();
    expect(screen.queryByText('Admin Content')).not.toBeInTheDocument();
  });
});
