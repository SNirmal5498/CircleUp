import { Link } from 'react-router-dom';
import { StatusNotice } from '../../shared/components/StatusNotice';

export function AdminUnauthorizedPage() {
  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Admin Access Required</h1>
      <StatusNotice
        title="ROLE_ADMIN session required"
        message="This route requires an authenticated ROLE_ADMIN session. Client-side guards only support UI navigation; backend APIs enforce real permissions."
        tone="danger"
      />
      <div style={{ marginTop: '1rem' }}>
        <Link to="/" className="cu-btn cu-btn--primary">
          Return to Admin Dashboard
        </Link>
      </div>
    </section>
  );
}
