import { useEffect } from 'react';
import { Navigate, Route, Routes, useLocation } from 'react-router-dom';
import {
  MAIN_LOGIN_URL,
  buildCentralLoginUrl,
  redirectToMainLogin,
} from '../features/auth/utils/portalRedirect';
import { StatusNotice } from '../shared/components/StatusNotice';
import { AdminProtectedRoute } from './guards/AdminProtectedRoute';
import { AdminLayout } from './layout/AdminLayout';
import { AdminDashboardPlaceholderPage } from './pages/AdminDashboardPlaceholderPage';
import { AdminNotFoundPage } from './pages/AdminNotFoundPage';
import { AdminProtectedConsolePage } from './pages/AdminProtectedConsolePage';
import { AdminReportsPage } from '../features/reports/pages/AdminReportsPage';
import { AdminUnauthorizedPage } from './pages/AdminUnauthorizedPage';
import { useAdminAuth } from './providers/adminAuthContext';

function CentralLoginRedirect({ nextPath }: { nextPath?: string }) {
  const { status, isAuthenticated, isAdmin } = useAdminAuth();
  const targetUrl = nextPath ? buildCentralLoginUrl(nextPath) : MAIN_LOGIN_URL;

  useEffect(() => {
    if (status !== 'loading' && !(isAuthenticated && isAdmin)) {
      redirectToMainLogin(targetUrl);
    }
  }, [status, isAuthenticated, isAdmin, targetUrl]);

  if (status === 'loading') {
    return (
      <main className="cu-auth-page">
        <StatusNotice
          title="Checking admin session"
          message="Verifying administrator session state..."
        />
      </main>
    );
  }

  if (isAuthenticated && isAdmin) {
    return <Navigate to="/console" replace />;
  }

  return (
    <main className="cu-auth-page">
      <StatusNotice
        title="Redirecting to Sign In"
        message="Opening the central CircleUp authentication page..."
      />
    </main>
  );
}

function AdminLoginRoute() {
  const location = useLocation();
  const params = new URLSearchParams(location.search);
  const next = params.get('next') ?? undefined;
  return <CentralLoginRedirect nextPath={next} />;
}

/**
 * Central route registry for Admin Portal.
 * All authentication uses the single central CircleUp login page (VITE_MAIN_LOGIN_URL).
 * The sidebar/topbar shell renders only after authentication and ROLE_ADMIN verification.
 */
export function AdminRoutes() {
  return (
    <Routes>
      <Route path="/" element={<CentralLoginRedirect nextPath="/console" />} />
      <Route path="/login" element={<AdminLoginRoute />} />
      <Route
        path="/unauthorized"
        element={
          <main className="cu-auth-page">
            <div style={{ width: '100%', maxWidth: '520px' }}>
              <AdminUnauthorizedPage />
            </div>
          </main>
        }
      />

      <Route element={<AdminProtectedRoute />}>
        <Route element={<AdminLayout />}>
          <Route path="/dashboard" element={<AdminDashboardPlaceholderPage />} />
          <Route path="/reports" element={<AdminReportsPage />} />
          <Route path="/console" element={<AdminProtectedConsolePage />} />
        </Route>
      </Route>

      <Route
        path="*"
        element={
          <main className="cu-auth-page">
            <div style={{ width: '100%', maxWidth: '520px' }}>
              <AdminNotFoundPage />
            </div>
          </main>
        }
      />
    </Routes>
  );
}
