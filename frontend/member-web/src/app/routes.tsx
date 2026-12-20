import { Navigate, Route, Routes } from 'react-router-dom';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { AlbumDetailPage } from '../features/media/pages/AlbumDetailPage';
import { MediaAlbumsPage } from '../features/media/pages/MediaAlbumsPage';
import {
  ADMIN_PORTAL_URL,
  MEMBER_HOME_PATH,
  isAdminRole,
  redirectToAdminPortal,
} from '../features/auth/utils/roleRouting';
import { StatusNotice } from '../shared/components/StatusNotice';
import { ProtectedRoute } from './guards/ProtectedRoute';
import { AppLayout } from './layout/AppLayout';
import { DashboardPlaceholderPage } from './pages/DashboardPlaceholderPage';
import { NotFoundPage } from './pages/NotFoundPage';
import { ProtectedWorkspacePlaceholderPage } from './pages/ProtectedWorkspacePlaceholderPage';
import { UnauthorizedPage } from './pages/UnauthorizedPage';
import { useAuth } from './providers/authContext';

function RootEntryRedirect() {
  const { status, isAuthenticated, user } = useAuth();

  if (status === 'loading') {
    return (
      <main className="cu-auth-page">
        <StatusNotice
          title="Checking session"
          message="Verifying authentication state..."
        />
      </main>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />;
  }

  if (isAdminRole(user?.roles)) {
    redirectToAdminPortal(ADMIN_PORTAL_URL);
    return (
      <main className="cu-auth-page">
        <StatusNotice
          title="Redirecting to Admin Portal"
          message="Administrator accounts use the CircleUp Admin Portal."
        />
      </main>
    );
  }

  return <Navigate to={MEMBER_HOME_PATH} replace />;
}

/**
 * Central route registry for Member Web.
 * Unauthenticated visitors always land on the unified Login / Sign Up entry page.
 */
export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<RootEntryRedirect />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/register" element={<RegisterPage />} />

      <Route element={<AppLayout />}>
        <Route path="/unauthorized" element={<UnauthorizedPage />} />

        <Route element={<ProtectedRoute />}>
          <Route path="/dashboard" element={<DashboardPlaceholderPage />} />
          <Route path="/workspace" element={<ProtectedWorkspacePlaceholderPage />} />
          <Route path="/media" element={<MediaAlbumsPage />} />
          <Route path="/media/albums/:albumId" element={<AlbumDetailPage />} />
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
