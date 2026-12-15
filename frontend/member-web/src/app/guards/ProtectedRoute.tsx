import { Navigate, Outlet, useLocation } from 'react-router-dom';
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
  redirectTo = '/unauthorized',
}: ProtectedRouteProps) {
  const { status, isAuthenticated, hasRole } = useAuth();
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

  if (requiredRoles && requiredRoles.length > 0) {
    const allowed = requiredRoles.some((role) => hasRole(role));
    if (!allowed) {
      return <Navigate to={redirectTo} replace state={{ from: location.pathname }} />;
    }
  }

  return <Outlet />;
}
