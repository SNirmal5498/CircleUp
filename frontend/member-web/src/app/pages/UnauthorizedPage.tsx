import { Link } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';

export function UnauthorizedPage() {
  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Unauthorized</h1>
      <StatusNotice
        title="Authentication or permission required"
        message="You do not currently have an active session or the required role to view that route. Note that backend services remain the authoritative enforcement boundary."
        tone="warning"
      />
      <div style={{ marginTop: '1rem' }}>
        <Link to="/" className="cu-btn cu-btn--primary">
          Return to Dashboard
        </Link>
      </div>
    </section>
  );
}
