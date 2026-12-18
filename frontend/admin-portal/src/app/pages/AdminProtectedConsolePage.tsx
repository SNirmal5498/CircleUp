import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAdminAuth } from '../providers/adminAuthContext';

export function AdminProtectedConsolePage() {
  const { user } = useAdminAuth();

  return (
    <section className="cu-card">
      <h1 style={{ marginTop: 0 }}>Admin Console</h1>
      <StatusNotice
        title="ROLE_ADMIN Protected Shell"
        message={`Authenticated administrator placeholder${user ? ` for ${user.email}` : ''}.`}
      />
    </section>
  );
}
