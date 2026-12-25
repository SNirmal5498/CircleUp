import { Navigate, Route, Routes, useLocation, useSearchParams } from 'react-router-dom';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ResetPasswordPage } from '../features/auth/pages/ResetPasswordPage';
import { VerifyEmailPage } from '../features/auth/pages/VerifyEmailPage';
import { EventsPage } from '../features/events';
import { ExpensesPage } from '../features/expenses';
import { GroupsPage } from '../features/groups/GroupsPage';
import { InvitationsPage } from '../features/invitations/InvitationsPage';
import { AlbumDetailPage } from '../features/media/pages/AlbumDetailPage';
import { MediaAlbumsPage } from '../features/media/pages/MediaAlbumsPage';
import { CallsPage } from '../features/calls/pages/CallsPage';
import { NotificationsPage } from '../features/notifications/pages/NotificationsPage';
import { ReportsPage } from '../features/reports/pages/ReportsPage';
import { ProfilePage } from '../features/profile/ProfilePage';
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

interface InvitationsRouteState {
  invitationIds?: unknown;
}

function isNonEmptyString(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0;
}

function GroupsRoute() {
  const { user } = useAuth();
  if (!user?.id) {
    return (
      <StatusNotice
        tone="warning"
        title="Authentication required"
        message="Unable to load groups without an authenticated user identifier."
      />
    );
  }
  return <GroupsPage memberUserId={user.id} />;
}

function InvitationsRoute() {
  const { user } = useAuth();
  const { state } = useLocation();
  const [searchParams] = useSearchParams();

  if (!user?.id) {
    return (
      <StatusNotice
        tone="warning"
        title="Authentication required"
        message="Unable to load invitations without an authenticated user identifier."
      />
    );
  }

  const stateIds = (state as InvitationsRouteState | null)?.invitationIds;
  const fromState = Array.isArray(stateIds)
    ? stateIds.filter((id): id is string => isNonEmptyString(id))
    : [];
  const fromQuery = searchParams
    .getAll('invitationId')
    .concat(
      (searchParams.get('invitationIds') ?? '')
        .split(',')
        .map((id) => id.trim()),
    )
    .filter(isNonEmptyString);

  const invitationIds = Array.from(new Set([...fromState, ...fromQuery]));

  return <InvitationsPage invitationIds={invitationIds} actingUserId={user.id} />;
}

function ProfileRoute() {
  const { user } = useAuth();
  if (!user?.id) {
    return (
      <StatusNotice
        tone="warning"
        title="Authentication required"
        message="Unable to load profile without an authenticated user identifier."
      />
    );
  }
  return <ProfilePage userId={user.id} fallbackEmail={user.email} />;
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
      <Route path="/verify-email" element={<VerifyEmailPage />} />
      <Route path="/forgot-password" element={<ForgotPasswordPage />} />
      <Route path="/reset-password" element={<ResetPasswordPage />} />

      <Route element={<AppLayout />}>
        <Route path="/unauthorized" element={<UnauthorizedPage />} />

        <Route element={<ProtectedRoute />}>
          <Route path="/dashboard" element={<DashboardPlaceholderPage />} />
          <Route path="/workspace" element={<ProtectedWorkspacePlaceholderPage />} />
          <Route path="/groups" element={<GroupsRoute />} />
          <Route path="/groups/:groupId/expenses" element={<ExpensesPage />} />
          <Route path="/expenses" element={<ExpensesPage />} />
          <Route path="/groups/:groupId/events" element={<EventsPage />} />
          <Route path="/events" element={<EventsPage />} />
          <Route path="/invitations" element={<InvitationsRoute />} />
          <Route path="/profile" element={<ProfileRoute />} />
          <Route path="/media" element={<MediaAlbumsPage />} />
          <Route path="/media/albums/:albumId" element={<AlbumDetailPage />} />
          <Route path="/calls" element={<CallsPage />} />
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/reports" element={<ReportsPage />} />
        </Route>

        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  );
}
