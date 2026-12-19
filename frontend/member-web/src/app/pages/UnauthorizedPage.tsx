import { Link } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAuth } from '../providers/authContext';

export function UnauthorizedPage() {
  const { isAuthenticated } = useAuth();

  return (
    <section className="cu-card" style={{ maxWidth: '560px', margin: '0 auto' }}>
      <h1 className="cu-page-title" style={{ marginBottom: '1rem' }}>
        Access required
      </h1>
      <StatusNotice
        title="Authentication or permission required"
        message="You do not currently have an active session or the required role to view that page."
        tone="warning"
      />
      <div className="cu-welcome-actions">
        {!isAuthenticated && (
          <Link to="/login" className="cu-btn cu-btn--primary">
            Sign In
          </Link>
        )}
        <Link to="/" className={isAuthenticated ? 'cu-btn cu-btn--primary' : 'cu-btn'}>
          Return to Dashboard
        </Link>
      </div>
    </section>
  );
}
