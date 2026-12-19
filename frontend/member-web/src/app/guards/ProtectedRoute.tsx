import { Navigate, Outlet, useLocation } from 'react-router-dom';
import {
  ADMIN_PORTAL_URL,
  isAdminRole,
  redirectToAdminPortal,
} from '../../features/auth/utils/roleRouting';
import { StatusNotice } from '../../shared/components/StatusNotice';
import type { Role } from '../../shared/types/auth';
import { useAuth } from '../providers/authContext';

interface ProtectedRouteProps {
  requiredRoles?: Role[];
  redirectTo?: string;
}

/**
 * Client-side navigation guard for UX flow only.
 * Authoritative authentication and authorization are always enforced by backend services.
 */
export function ProtectedRoute({
  requiredRoles,
  redirectTo = '/login',
}: ProtectedRouteProps) {
  const { status, isAuthenticated, user, hasRole } = useAuth();
  const location = useLocation();

  if (status === 'loading') {
    return (
      <div className="cu-content">
        <StatusNotice
          title="Checking session"
          message="Verifying authentication state..."
        />
      </div>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to={redirectTo} replace state={{ from: location.pathname }} />;
  }

  // Prevent ROLE_ADMIN accounts from landing on member-only dashboards.
  if (isAdminRole(user?.roles) && !requiredRoles?.includes('ROLE_ADMIN')) {
    redirectToAdminPortal(ADMIN_PORTAL_URL);
    return (
      <div className="cu-content">
        <StatusNotice
          title="Redirecting to Admin Portal"
          message="Administrator accounts use the CircleUp Admin Portal."
        />
      </div>
    );
  }

  if (requiredRoles && requiredRoles.length > 0) {
    const allowed = requiredRoles.some((role) => hasRole(role));
    if (!allowed) {
      return <Navigate to="/unauthorized" replace state={{ from: location.pathname }} />;
    }
  }

  return <Outlet />;
}
