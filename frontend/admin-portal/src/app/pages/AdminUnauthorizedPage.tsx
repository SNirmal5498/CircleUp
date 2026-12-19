import { StatusNotice } from '../../shared/components/StatusNotice';
import { MAIN_LOGIN_URL } from '../../features/auth/utils/portalRedirect';
import { useAdminAuth } from '../providers/adminAuthContext';

export function AdminUnauthorizedPage() {
  const { isAuthenticated, isAdmin } = useAdminAuth();

  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Admin Access Required</h1>
      <StatusNotice
        title="ROLE_ADMIN session required"
        message="This route requires an authenticated ROLE_ADMIN session. Client-side guards only support UI navigation; backend APIs enforce real permissions."
        tone="danger"
      />
      <div className="cu-topbar-actions" style={{ marginTop: '1rem' }}>
        {!(isAuthenticated && isAdmin) && (
          <a href={MAIN_LOGIN_URL} className="cu-btn cu-btn--primary">
            Go to CircleUp Sign In
          </a>
        )}
      </div>
    </section>
  );
}
