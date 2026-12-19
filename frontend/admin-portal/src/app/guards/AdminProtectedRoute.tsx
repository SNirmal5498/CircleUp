import { useEffect } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import {
  buildCentralLoginUrl,
  redirectToMainLogin,
} from '../../features/auth/utils/portalRedirect';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAdminAuth } from '../providers/adminAuthContext';

/**
 * Client-side admin guard requiring ROLE_ADMIN for navigation UX only.
 * Unauthenticated visitors are redirected to the central CircleUp login page.
 * Backend services remain solely responsible for enforcing administrative permissions.
 */
export function AdminProtectedRoute() {
  const { status, isAuthenticated, isAdmin } = useAdminAuth();
  const location = useLocation();
  const centralLoginUrl = buildCentralLoginUrl(location.pathname);

  useEffect(() => {
    if (status !== 'loading' && !isAuthenticated) {
      redirectToMainLogin(centralLoginUrl);
    }
  }, [status, isAuthenticated, centralLoginUrl]);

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

  if (!isAuthenticated) {
    return (
      <main className="cu-auth-page">
        <StatusNotice
          title="Redirecting to Sign In"
          message="Please sign in through the central CircleUp authentication page."
        />
      </main>
    );
  }

  if (!isAdmin) {
    return <Navigate to="/unauthorized" replace state={{ from: location.pathname }} />;
  }

  return <Outlet />;
}
