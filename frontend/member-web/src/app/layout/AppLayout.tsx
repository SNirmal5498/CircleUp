import { useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  BellIcon,
  BrandMarkIcon,
  CalendarIcon,
  CloseIcon,
  HomeIcon,
  ImageIcon,
  LayoutGridIcon,
  LogOutIcon,
  MailIcon,
  MapPinIcon,
  MenuIcon,
  PhoneIcon,
  UserIcon,
  UsersIcon,
  WalletIcon,
} from '../../shared/components/Icons';
import { useAuth } from '../providers/authContext';
import { REGISTERED_NAV_ITEMS, UPCOMING_NAV_GROUPS, type NavIconKey } from './navItems';

function renderNavIcon(icon: NavIconKey) {
  const size = 17;
  switch (icon) {
    case 'home':
      return <HomeIcon size={size} />;
    case 'workspace':
      return <LayoutGridIcon size={size} />;
    case 'profile':
      return <UserIcon size={size} />;
    case 'groups':
      return <UsersIcon size={size} />;
    case 'invitations':
      return <MailIcon size={size} />;
    case 'expenses':
      return <WalletIcon size={size} />;
    case 'events':
      return <CalendarIcon size={size} />;
    case 'media':
      return <ImageIcon size={size} />;
    case 'location':
      return <MapPinIcon size={size} />;
    case 'notifications':
      return <BellIcon size={size} />;
    case 'calls':
      return <PhoneIcon size={size} />;
  }
}

function getPageTitle(pathname: string): string {
  if (pathname.startsWith('/media/albums/')) {
    return 'Album Details';
  }
  if (pathname === '/expenses' || /^\/groups\/[^/]+\/expenses\/?$/.test(pathname)) {
    return 'Expenses';
  }
  switch (pathname) {
    case '/':
    case '/dashboard':
      return 'Dashboard';
    case '/workspace':
      return 'Member Workspace';
    case '/profile':
      return 'Profile';
    case '/groups':
      return 'Groups';
    case '/invitations':
      return 'Invitations';
    case '/media':
      return 'Media Albums';
    case '/unauthorized':
      return 'Access Required';
    default:
      return 'CircleUp';
  }
}

function getUserInitial(email: string): string {
  const trimmed = email.trim();
  return trimmed.length > 0 ? trimmed.charAt(0).toUpperCase() : 'M';
}

export function AppLayout() {
  const { isAuthenticated, user, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [drawerOpen, setDrawerOpen] = useState(false);

  const pageTitle = getPageTitle(location.pathname);

  function handleSignOut() {
    setDrawerOpen(false);
    void logout().finally(() => {
      navigate('/login', { replace: true });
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
        aria-label="Primary navigation"
      >
        <div className="cu-sidebar-header">
          <Link to="/dashboard" className="cu-brand" onClick={closeDrawer}>
            <span className="cu-brand-mark">
              <BrandMarkIcon size={17} />
            </span>
            <span>CircleUp</span>
            <span className="cu-badge cu-badge--primary">Member</span>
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
          <div className="cu-nav-group">
            <div className="cu-nav-section">Overview</div>
            {REGISTERED_NAV_ITEMS.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/'}
                onClick={closeDrawer}
                className={({ isActive }) =>
                  isActive ? 'cu-nav-link cu-nav-link--active' : 'cu-nav-link'
                }
              >
                {renderNavIcon(item.icon)}
                <span>{item.label}</span>
              </NavLink>
            ))}
          </div>

          {UPCOMING_NAV_GROUPS.map((group) => (
            <div key={group.section} className="cu-nav-group">
              <div className="cu-nav-section">{group.section}</div>
              {group.items.map((item) => (
                <span
                  key={item.label}
                  className="cu-nav-item--soon"
                  title={`${item.label} is coming soon`}
                  aria-disabled="true"
                >
                  <span className="cu-nav-item-left">
                    {renderNavIcon(item.icon)}
                    <span>{item.label}</span>
                  </span>
                  <span className="cu-badge">Soon</span>
                </span>
              ))}
            </div>
          ))}
        </nav>

        {isAuthenticated && user && (
          <div className="cu-sidebar-footer">
            <div className="cu-user-pill">
              <span className="cu-user-avatar" aria-hidden="true">
                {getUserInitial(user.email)}
              </span>
              <div className="cu-user-meta">
                <span className="cu-user-email" title={user.email}>
                  {user.email}
                </span>
                <span className="cu-user-role">Member account</span>
              </div>
            </div>
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--block"
              onClick={handleSignOut}
              style={{ justifyContent: 'flex-start' }}
            >
              <LogOutIcon size={16} />
              <span>Sign Out</span>
            </button>
          </div>
        )}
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
            <div className="cu-breadcrumb" aria-label="Breadcrumb">
              <span className="cu-breadcrumb-root">CircleUp</span>
              <span className="cu-breadcrumb-sep" aria-hidden="true">
                /
              </span>
              <span className="cu-breadcrumb-current">{pageTitle}</span>
            </div>
          </div>

          <div className="cu-topbar-actions">
            {isAuthenticated && user ? (
              <>
                <span className="cu-topbar-user" title={user.email}>
                  <span className="cu-user-avatar cu-user-avatar--sm" aria-hidden="true">
                    {getUserInitial(user.email)}
                  </span>
                  <span className="cu-topbar-user-email">{user.email}</span>
                </span>
                <button type="button" className="cu-btn cu-btn--sm" onClick={handleSignOut}>
                  Sign Out
                </button>
              </>
            ) : (
              <>
                <Link to="/login" className="cu-btn cu-btn--ghost cu-btn--sm">
                  Sign In
                </Link>
                <Link to="/register" className="cu-btn cu-btn--primary cu-btn--sm">
                  Create Account
                </Link>
              </>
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
