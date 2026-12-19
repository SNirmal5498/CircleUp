import { Link } from 'react-router-dom';
import {
  ArrowRightIcon,
  CheckCircleIcon,
  FlagIcon,
  ScaleIcon,
  ShieldIcon,
} from '../../shared/components/AdminIcons';
import { useAdminAuth } from '../providers/adminAuthContext';

export function AdminProtectedConsolePage() {
  const { user } = useAdminAuth();

  return (
    <div className="cu-stack">
      <section className="cu-overview-hero" aria-labelledby="admin-console-heading">
        <div className="cu-overview-copy">
          <div className="cu-overview-kicker">
            <span className="cu-badge cu-badge--primary">Protected Console</span>
            <span className="cu-badge cu-badge--success">
              <CheckCircleIcon size={12} />
              <span>ROLE_ADMIN verified</span>
            </span>
          </div>
          <h1 id="admin-console-heading" className="cu-overview-title">
            Admin Console
          </h1>
          <p className="cu-overview-subtitle">
            Authenticated administrator workspace{user ? ` for ${user.email}` : ''}. Authoritative
            authorization is enforced by backend services.
          </p>
        </div>

        <Link to="/dashboard" className="cu-btn">
          <span>Platform Overview</span>
          <ArrowRightIcon size={15} />
        </Link>
      </section>

      <div className="cu-two-col">
        <article className="cu-card">
          <div className="cu-panel-header">
            <div>
              <h2 className="cu-panel-title">Security Boundary</h2>
              <p className="cu-panel-subtitle">Session &amp; role enforcement status.</p>
            </div>
            <span className="cu-stat-icon" aria-hidden="true">
              <ShieldIcon size={18} />
            </span>
          </div>
          <p className="cu-muted" style={{ marginBottom: 0 }}>
            This console requires an active <code>ROLE_ADMIN</code> session backed by in-memory
            JWT tokens and rotating <code>HttpOnly</code> refresh cookies. Client-side guards only
            control UI navigation.
          </p>
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <div>
              <h2 className="cu-panel-title">Upcoming Admin Modules</h2>
              <p className="cu-panel-subtitle">Planned operational tools from partner services.</p>
            </div>
          </div>
          <ul className="cu-service-list">
            <li className="cu-service-row">
              <div className="cu-service-main">
                <span className="cu-service-icon" aria-hidden="true">
                  <ScaleIcon size={16} />
                </span>
                <div className="cu-service-meta">
                  <div className="cu-service-name">Platform Rules</div>
                  <p className="cu-service-detail">Owned by Agent 3 — integration pending.</p>
                </div>
              </div>
              <span className="cu-badge cu-badge--muted">Coming Soon</span>
            </li>
            <li className="cu-service-row">
              <div className="cu-service-main">
                <span className="cu-service-icon" aria-hidden="true">
                  <FlagIcon size={16} />
                </span>
                <div className="cu-service-meta">
                  <div className="cu-service-name">Moderation Reports</div>
                  <p className="cu-service-detail">Owned by Agent 4 — integration pending.</p>
                </div>
              </div>
              <span className="cu-badge cu-badge--muted">Coming Soon</span>
            </li>
          </ul>
        </article>
      </div>
    </div>
  );
}
