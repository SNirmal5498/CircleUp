import { Link } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAuth } from '../providers/authContext';

export function DashboardPlaceholderPage() {
  const { isAuthenticated, user } = useAuth();

  return (
    <section>
      <div className="cu-card">
        <h1 style={{ marginTop: 0 }}>CircleUp Member Dashboard</h1>
        <p className="cu-muted">
          Frontend application shell is initialized. Feature pages are owned by Agents 2, 3, and 4
          and will be registered in the central route registry upon feature handoff.
        </p>

        <StatusNotice
          title="Authentication Foundation Active"
          message={
            isAuthenticated && user
              ? `Active session for ${user.email}.`
              : 'No active session. Authentication flows will connect once backend Auth APIs are finalized.'
          }
          tone={isAuthenticated ? 'neutral' : 'warning'}
        />

        <div className="cu-grid">
          <div className="cu-card">
            <h2 style={{ marginTop: 0, fontSize: '1rem' }}>API Client</h2>
            <p className="cu-muted">
              Configured to target <code>/api</code> via Axios with normalized error handling and
              pluggable token storage.
            </p>
          </div>

          <div className="cu-card">
            <h2 style={{ marginTop: 0, fontSize: '1rem' }}>Protected Routes</h2>
            <p className="cu-muted">
              Sample protected route guard check:{' '}
              <Link to="/workspace">Open protected workspace</Link>
            </p>
          </div>
        </div>
      </div>
    </section>
  );
}
