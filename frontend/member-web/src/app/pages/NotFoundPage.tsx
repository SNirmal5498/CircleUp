import { Link } from 'react-router-dom';

export function NotFoundPage() {
  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Page Not Found</h1>
      <p className="cu-muted">
        The requested route does not exist in the Member Web route registry.
      </p>
      <Link to="/" className="cu-btn cu-btn--primary">
        Back to Dashboard
      </Link>
    </section>
  );
}
