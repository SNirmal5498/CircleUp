import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAdminAuth } from '../providers/adminAuthContext';

interface AdminProtectedRouteProps {
  redirectTo?: string;
}

/**
 * Client-side admin guard requiring ROLE_ADMIN for navigation UX only.
 * Backend services remain solely responsible for enforcing administrative permissions.
 */
export function AdminProtectedRoute({
  redirectTo = '/unauthorized',
}: AdminProtectedRouteProps) {
  const { status, isAuthenticated, isAdmin } = useAdminAuth();
  const location = useLocation();

  if (status === 'loading') {
    return (
      <div className="cu-content">
        <StatusNotice
          title="Checking admin session"
          message="Verifying administrator session state..."
        />
      </div>
    );
  }

  if (!isAuthenticated || !isAdmin) {
    return <Navigate to={redirectTo} replace state={{ from: location.pathname }} />;
  }

  return <Outlet />;
}
