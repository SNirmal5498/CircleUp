import { NavLink, Outlet } from 'react-router-dom';
import { useAuth } from '../providers/authContext';
import { PLANNED_FEATURE_SLOTS, REGISTERED_NAV_ITEMS } from './navItems';

export function AppLayout() {
  const { isAuthenticated, user } = useAuth();

  return (
    <div className="cu-shell">
      <aside className="cu-sidebar" aria-label="Primary navigation">
        <div className="cu-brand">
          <span>CircleUp</span>
          <span className="cu-badge cu-badge--primary">Member</span>
        </div>

        <nav className="cu-nav">
          <div className="cu-nav-section">Core</div>
          {REGISTERED_NAV_ITEMS.map((item) => (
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
          {PLANNED_FEATURE_SLOTS.map((slot) => (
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
          <strong>CircleUp Member Web</strong>
          <span className="cu-muted">
            {isAuthenticated && user ? `Signed in: ${user.email}` : 'Not authenticated'}
          </span>
        </header>

        <main className="cu-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
