import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  ActivityIcon,
  BellIcon,
  BrandMarkIcon,
  CalendarIcon,
  CloseIcon,
  HomeIcon,
  ImageIcon,
  LogOutIcon,
  MailIcon,
  MapPinIcon,
  MenuIcon,
  PhoneIcon,
  UserIcon,
  UsersIcon,
  WalletIcon,
} from '../../shared/components/Icons';
import { ThemeSwitcher } from '../../shared/components/ThemeSwitcher';
import { useAuth } from '../providers/authContext';
import {
  MOBILE_NAV_ITEMS,
  REGISTERED_NAV_ITEMS,
  UPCOMING_NAV_GROUPS,
  type NavIconKey,
} from './navItems';

function renderNavIcon(icon: NavIconKey, size = 17) {
  switch (icon) {
    case 'home':
      return <HomeIcon size={size} />;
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
    case 'reports':
      return <ActivityIcon size={size} />;
  }
}

function getPageTitle(pathname: string): string {
  if (pathname.startsWith('/media/albums/')) {
    return 'Album Details';
  }
  if (pathname === '/expenses' || /^\/groups\/[^/]+\/expenses\/?$/.test(pathname)) {
    return 'Expenses';
  }
  if (pathname === '/events' || /^\/groups\/[^/]+\/events\/?$/.test(pathname)) {
    return 'Events';
  }
  switch (pathname) {
    case '/':
    case '/dashboard':
    case '/workspace':
      return 'Home';
    case '/profile':
      return 'Profile';
    case '/groups':
      return 'Groups';
    case '/invitations':
      return 'Invitations';
    case '/media':
      return 'Media Albums';
    case '/calls':
      return 'Calls';
    case '/notifications':
      return 'Notifications';
    case '/reports':
      return 'Reports';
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
  const [userMenuOpen, setUserMenuOpen] = useState(false);
  const userMenuRef = useRef<HTMLDivElement | null>(null);

  const pageTitle = getPageTitle(location.pathname);

  useEffect(() => {
    if (!userMenuOpen) return;
    function handleOutsideClick(event: MouseEvent) {
      if (userMenuRef.current && !userMenuRef.current.contains(event.target as Node)) {
        setUserMenuOpen(false);
      }
    }
    document.addEventListener('mousedown', handleOutsideClick);
    return () => document.removeEventListener('mousedown', handleOutsideClick);
  }, [userMenuOpen]);

  function handleSignOut() {
    setDrawerOpen(false);
    setUserMenuOpen(false);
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
          <Link to="/dashboard" className="cu-brand cu-brand--inverse" onClick={closeDrawer}>
            <span className="cu-brand-mark">
              <BrandMarkIcon size={17} />
            </span>
            <span>CircleUp</span>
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
            {REGISTERED_NAV_ITEMS.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/dashboard'}
                onClick={closeDrawer}
                className={({ isActive }) =>
                  isActive || (item.to === '/dashboard' && location.pathname === '/workspace')
                    ? 'cu-nav-link cu-nav-link--active'
                    : 'cu-nav-link'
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
                </span>
              ))}
            </div>
          ))}
        </nav>

        {isAuthenticated && user && (
          <div className="cu-sidebar-footer">
            <Link to="/profile" className="cu-user-pill cu-user-pill--link" onClick={closeDrawer}>
              <span className="cu-user-avatar" aria-hidden="true">
                {getUserInitial(user.email)}
              </span>
              <div className="cu-user-meta">
                <span className="cu-user-email" title={user.email}>
                  {user.email}
                </span>
                <span className="cu-user-role">Member profile</span>
              </div>
            </Link>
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
            <ThemeSwitcher />
            {isAuthenticated && user ? (
              <div className="cu-user-menu" ref={userMenuRef}>
                <button
                  type="button"
                  className="cu-user-menu-trigger"
                  aria-haspopup="menu"
                  aria-expanded={userMenuOpen}
                  aria-label="Account menu"
                  onClick={() => setUserMenuOpen((open) => !open)}
                >
                  <span className="cu-user-avatar cu-user-avatar--sm" aria-hidden="true">
                    {getUserInitial(user.email)}
                  </span>
                  <span className="cu-topbar-user-email">{user.email}</span>
                </button>
                {userMenuOpen ? (
                  <div className="cu-user-menu-popover" role="menu">
                    <div className="cu-user-menu-header">
                      <span className="cu-user-menu-email">{user.email}</span>
                    </div>
                    <Link
                      to="/profile"
                      role="menuitem"
                      className="cu-user-menu-item"
                      onClick={() => setUserMenuOpen(false)}
                    >
                      <UserIcon size={16} />
                      <span>Profile</span>
                    </Link>
                    <button
                      type="button"
                      role="menuitem"
                      className="cu-user-menu-item cu-user-menu-item--danger"
                      onClick={handleSignOut}
                    >
                      <LogOutIcon size={16} />
                      <span>Sign Out</span>
                    </button>
                  </div>
                ) : null}
              </div>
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

        <main className="cu-content cu-content--with-bottom-nav">
          <Outlet />
        </main>

        {isAuthenticated && (
          <nav className="cu-bottom-nav" aria-label="Mobile navigation">
            {MOBILE_NAV_ITEMS.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                end={item.to === '/dashboard'}
                aria-label={`${item.label} mobile`}
                className={({ isActive }) =>
                  isActive || (item.to === '/dashboard' && location.pathname === '/workspace')
                    ? 'cu-bottom-nav-link cu-bottom-nav-link--active'
                    : 'cu-bottom-nav-link'
                }
              >
                {renderNavIcon(item.icon, 20)}
                <span>{item.label}</span>
              </NavLink>
            ))}
          </nav>
        )}
      </div>
    </div>
  );
}
