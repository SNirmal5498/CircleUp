import { Link } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAdminAuth } from '../providers/adminAuthContext';

export function AdminDashboardPlaceholderPage() {
  const { isAuthenticated, isAdmin, user } = useAdminAuth();

  return (
    <section>
      <div className="cu-card">
        <h1 style={{ marginTop: 0 }}>CircleUp Admin Dashboard</h1>
        <p className="cu-muted">
          Admin Portal shell is initialized. Rules (Agent 3) and moderation reports (Agent 4)
          will be registered here when those feature modules are ready.
        </p>

        <StatusNotice
          title="Administrator Authorization Foundation"
          message={
            isAuthenticated && isAdmin && user
              ? `Active administrator session for ${user.email}.`
              : 'No active ROLE_ADMIN session. Backend authorization remains the authoritative security boundary.'
          }
          tone={isAuthenticated && isAdmin ? 'neutral' : 'warning'}
        />

        <div className="cu-grid">
          <div className="cu-card">
            <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Protected Admin Route</h2>
            <p className="cu-muted">
              Verify <code>ROLE_ADMIN</code> route guard:{' '}
              <Link to="/console">Open admin console</Link>
            </p>
          </div>
          <div className="cu-card">
            <h2 style={{ marginTop: 0, fontSize: '1rem' }}>API Client</h2>
            <p className="cu-muted">
              Shared Axios client targets <code>/api</code> with Bearer header injection and
              normalized error handling.
            </p>
          </div>
        </div>
      </div>
    </section>
  );
}
