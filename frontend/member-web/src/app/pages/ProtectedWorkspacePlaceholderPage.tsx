import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAuth } from '../providers/authContext';

export function ProtectedWorkspacePlaceholderPage() {
  const { user } = useAuth();

  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Member Workspace</h1>
      <StatusNotice
        title="Protected Route Shell"
        message={`Authenticated view placeholder${user ? ` for ${user.email}` : ''}.`}
      />
    </section>
  );
}
