import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { BrandMarkIcon } from '../../../shared/components/Icons';
import { useTheme } from '../../../shared/theme/themeContext';

interface AuthSplitShellProps {
  headingId: string;
  children: ReactNode;
}

function SunIcon() {
  return (
    <svg
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.9"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <circle cx="12" cy="12" r="4" />
      <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41" />
    </svg>
  );
}

function MoonIcon() {
  return (
    <svg
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.9"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
    </svg>
  );
}

export function AuthSplitShell({ headingId, children }: AuthSplitShellProps) {
  const { resolvedTheme, setPreference } = useTheme();
  const isDark = resolvedTheme === 'dark';

  return (
    <main className="cu-auth-page">
      <button
        type="button"
        className="cu-auth-theme-icon-btn"
        aria-label={isDark ? 'Switch to light theme' : 'Switch to dark theme'}
        title={isDark ? 'Switch to light theme' : 'Switch to dark theme'}
        onClick={() => setPreference(isDark ? 'light' : 'dark')}
      >
        {isDark ? <SunIcon /> : <MoonIcon />}
      </button>

      <section className="cu-auth-card" aria-labelledby={headingId}>
        <Link to="/login" className="cu-auth-card-logo">
          <span className="cu-brand-mark">
            <BrandMarkIcon size={17} />
          </span>
          <span>CircleUp</span>
        </Link>

        {children}
      </section>
    </main>
  );
}
