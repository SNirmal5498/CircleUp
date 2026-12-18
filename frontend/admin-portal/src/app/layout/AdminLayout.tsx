import { NavLink, Outlet } from 'react-router-dom';
import { useAdminAuth } from '../providers/adminAuthContext';
import { ADMIN_NAV_ITEMS, PLANNED_ADMIN_FEATURE_SLOTS } from './navItems';

export function AdminLayout() {
  const { isAuthenticated, isAdmin, user } = useAdminAuth();

  return (
    <div className="cu-shell">
      <aside className="cu-sidebar" aria-label="Admin navigation">
        <div className="cu-brand">
          <span>CircleUp</span>
          <span className="cu-badge cu-badge--primary">Admin</span>
        </div>

        <nav className="cu-nav">
          <div className="cu-nav-section">Platform</div>
          {ADMIN_NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/'}
              className={({ isActive }) =>
                isActive ? 'cu-nav-link cu-nav-link--active' : 'cu-nav-link'
              }
            >
              <span>{item.label}</span>
            </NavLink>
          ))}

          <div className="cu-nav-section">Feature Slots (Sprint 3)</div>
          {PLANNED_ADMIN_FEATURE_SLOTS.map((slot) => (
            <span
              key={slot.label}
              className="cu-nav-item--disabled"
              title={`Owned by ${slot.owner}`}
            >
              <span>{slot.label}</span>
              <span className="cu-badge">{slot.owner}</span>
            </span>
          ))}
        </nav>
      </aside>

      <div className="cu-main">
        <header className="cu-topbar">
          <strong>CircleUp Admin Portal</strong>
          <span className="cu-muted">
            {isAuthenticated && user
              ? `${user.email}${isAdmin ? ' (ROLE_ADMIN)' : ' (No admin role)'}`
              : 'Not authenticated'}
          </span>
        </header>

        <main className="cu-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
