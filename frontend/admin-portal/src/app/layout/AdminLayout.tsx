import { useState } from 'react';
import { Link, NavLink, Outlet } from 'react-router-dom';
import { MAIN_LOGIN_URL, redirectToMainLogin } from '../../features/auth/utils/portalRedirect';
import {
  CloseIcon,
  DashboardIcon,
  FlagIcon,
  LogOutIcon,
  MenuIcon,
  ScaleIcon,
  ShieldIcon,
  TerminalIcon,
} from '../../shared/components/AdminIcons';
import { useAdminAuth } from '../providers/adminAuthContext';
import { ADMIN_NAV_ITEMS, PLANNED_ADMIN_FEATURE_SLOTS } from './navItems';

function renderNavIcon(path: string) {
  if (path === '/dashboard') {
    return <DashboardIcon size={17} />;
  }
  if (path === '/reports') {
    return <FlagIcon size={17} />;
  }
  return <TerminalIcon size={17} />;
}

function renderSlotIcon(label: string) {
  if (label.toLowerCase().includes('rule')) {
    return <ScaleIcon size={17} />;
  }
  return <FlagIcon size={17} />;
}

export function AdminLayout() {
  const { isAuthenticated, isAdmin, user, logout } = useAdminAuth();
  const [drawerOpen, setDrawerOpen] = useState(false);

  function handleSignOut() {
    setDrawerOpen(false);
    void logout().finally(() => {
      redirectToMainLogin(MAIN_LOGIN_URL);
    });
  }

  function closeDrawer() {
    setDrawerOpen(false);
  }

  return (
    <div className="cu-shell">
      <div
        className={drawerOpen ? 'cu-sidebar-backdrop cu-sidebar-backdrop--open' : 'cu-sidebar-backdrop'}
        onClick={closeDrawer}
        aria-hidden="true"
      />

      <aside
        className={drawerOpen ? 'cu-sidebar cu-sidebar--open' : 'cu-sidebar'}
        aria-label="Admin navigation"
      >
        <div className="cu-sidebar-header">
          <Link to="/dashboard" className="cu-brand" onClick={closeDrawer}>
            <span className="cu-brand-mark" aria-hidden="true">
              <ShieldIcon size={16} />
            </span>
            <span>CircleUp</span>
            <span className="cu-badge cu-badge--primary">Admin</span>
          </Link>
          <button
            type="button"
            className="cu-sidebar-close"
            onClick={closeDrawer}
            aria-label="Close navigation menu"
          >
            <CloseIcon size={18} />
          </button>
        </div>

        <nav className="cu-nav">
          <div className="cu-nav-section">Platform</div>
          {ADMIN_NAV_ITEMS.map((item) => (
            <NavLink
              key={item.to}
              to={item.to}
              end={item.to === '/dashboard'}
              onClick={closeDrawer}
              className={({ isActive }) =>
                isActive ? 'cu-nav-link cu-nav-link--active' : 'cu-nav-link'
              }
            >
              <span className="cu-nav-item-left">
                {renderNavIcon(item.to)}
                <span>{item.label}</span>
              </span>
            </NavLink>
          ))}

          <div className="cu-nav-section">Feature Slots (Sprint 3)</div>
          {PLANNED_ADMIN_FEATURE_SLOTS.map((slot) => (
            <span
              key={slot.label}
              className="cu-nav-item--disabled"
              title={`Owned by ${slot.owner}`}
              aria-disabled="true"
            >
              <span className="cu-nav-item-left">
                {renderSlotIcon(slot.label)}
                <span>{slot.label}</span>
              </span>
              <span className="cu-badge">{slot.owner}</span>
            </span>
          ))}
        </nav>
      </aside>

      <div className="cu-main">
        <header className="cu-topbar">
          <div className="cu-topbar-left">
            <button
              type="button"
              className="cu-menu-btn"
              onClick={() => setDrawerOpen(true)}
              aria-label="Open navigation menu"
              aria-expanded={drawerOpen}
            >
              <MenuIcon size={19} />
            </button>
            <strong className="cu-topbar-title">CircleUp Admin Portal</strong>
          </div>

          <div className="cu-topbar-actions">
            {isAuthenticated && user ? (
              <>
                <span className="cu-topbar-identity">
                  <span className="cu-topbar-email" title={user.email}>
                    {user.email}
                  </span>
                  {isAdmin ? (
                    <span className="cu-badge cu-badge--primary">ROLE_ADMIN</span>
                  ) : (
                    <span className="cu-badge cu-badge--warning">No admin role</span>
                  )}
                </span>
                <button type="button" className="cu-btn cu-btn--sm" onClick={handleSignOut}>
                  <LogOutIcon size={15} />
                  <span>Sign Out</span>
                </button>
              </>
            ) : (
              <a href={MAIN_LOGIN_URL} className="cu-btn cu-btn--primary cu-btn--sm">
                Sign In
              </a>
            )}
          </div>
        </header>

        <main className="cu-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
