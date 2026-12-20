import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../app/providers/authContext';
import {
  BrandMarkIcon,
  CalendarIcon,
  UsersIcon,
  WalletIcon,
} from '../../../shared/components/Icons';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { authApi } from '../api/authApi';
import { PasswordInput } from '../components/PasswordInput';
import {
  ADMIN_PORTAL_URL,
  isAdminRole,
  redirectToAdminPortal,
  resolveMemberPostAuthDestination,
} from '../utils/roleRouting';
import {
  presentAuthError,
  validateLoginForm,
  type LoginFormErrors,
  type PresentedAuthError,
} from '../utils/validation';

export function LoginPage() {
  const { isAuthenticated, user, setSession } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const requestedFrom =
    location.state && typeof location.state === 'object'
      ? (location.state as { from?: unknown }).from
      : undefined;
  const requestedPath = typeof requestedFrom === 'string' ? requestedFrom : undefined;
  const nextQueryParam = new URLSearchParams(location.search).get('next');

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<LoginFormErrors>({});
  const [apiError, setApiError] = useState<PresentedAuthError | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (isAuthenticated) {
    if (isAdminRole(user?.roles)) {
      const target = resolveMemberPostAuthDestination(user?.roles, requestedPath, nextQueryParam);
      redirectToAdminPortal(target.type === 'admin' ? target.url : ADMIN_PORTAL_URL);
      return (
        <main className="cu-auth-page">
          <StatusNotice
            title="Redirecting to Admin Portal"
            message="Administrator accounts use the CircleUp Admin Portal."
          />
        </main>
      );
    }
    const target = resolveMemberPostAuthDestination(user?.roles, requestedPath, nextQueryParam);
    return <Navigate to={target.type === 'member' ? target.path : '/dashboard'} replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setApiError(null);

    const validationErrors = validateLoginForm(email, password);
    setFieldErrors(validationErrors);
    if (Object.keys(validationErrors).length > 0) {
      return;
    }

    setIsSubmitting(true);
    try {
      const response = await authApi.login({
        email: email.trim(),
        password,
      });
      setSession({
        accessToken: response.accessToken,
        user: response.user,
      });
      const destination = resolveMemberPostAuthDestination(
        response.user.roles,
        requestedPath,
        nextQueryParam,
      );
      if (destination.type === 'admin') {
        redirectToAdminPortal(destination.url);
        return;
      }
      navigate(destination.path, { replace: true });
    } catch (error) {
      const presented = presentAuthError(error, 'login');
      setApiError(presented);
      if (Object.keys(presented.fieldErrors).length > 0) {
        setFieldErrors((prev) => ({
          ...prev,
          email: presented.fieldErrors.email ?? prev.email,
          password: presented.fieldErrors.password ?? prev.password,
        }));
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <main className="cu-auth-page">
      <div className="cu-auth-split">
        <aside className="cu-auth-showcase" aria-label="About CircleUp">
          <div>
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>

            <div className="cu-auth-showcase-copy">
              <h2>Your circle starts here.</h2>
              <p>
                Reconnect with friends, plan moments together, and keep everything organized in
                one place.
              </p>
            </div>

            <div className="cu-auth-feature-list">
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <UsersIcon size={15} />
                </span>
                <span>Private groups for close friends &amp; roommates</span>
              </div>
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <CalendarIcon size={15} />
                </span>
                <span>Shared calendars, outings, and effortless RSVPs</span>
              </div>
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <WalletIcon size={15} />
                </span>
                <span>Fair expense splitting without the awkward math</span>
              </div>
            </div>
          </div>

          <div className="cu-auth-showcase-footer">
            Your people. Your plans. Your moments.
          </div>
        </aside>

        <section className="cu-auth-form-pane" aria-labelledby="login-heading">
          <div className="cu-auth-mobile-brand">
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>
          </div>

          <nav className="cu-auth-tabs" aria-label="Authentication mode">
            <Link to="/login" state={location.state} className="cu-auth-tab cu-auth-tab--active">
              Sign In
            </Link>
            <Link to="/register" state={location.state} className="cu-auth-tab">
              Sign Up
            </Link>
          </nav>

          <div className="cu-auth-header">
            <h1 id="login-heading" className="cu-auth-title">
              Sign in to CircleUp
            </h1>
            <p className="cu-auth-subtitle">
              Welcome back. Enter your details to continue.
            </p>
          </div>

          {apiError && (
            <div className="cu-notice cu-notice--danger" role="alert">
              <strong>{apiError.title}</strong>
              <p className="cu-notice-body">{apiError.message}</p>
              {apiError.correlationId && (
                <p className="cu-error-meta">Reference ID: {apiError.correlationId}</p>
              )}
            </div>
          )}

          <form className="cu-form" onSubmit={handleSubmit} noValidate>
            <div className="cu-field">
              <label className="cu-label" htmlFor="login-email">
                Email address
              </label>
              <input
                id="login-email"
                name="email"
                type="email"
                autoComplete="email"
                className={fieldErrors.email ? 'cu-input cu-input--error' : 'cu-input'}
                placeholder="you@example.com"
                value={email}
                disabled={isSubmitting}
                aria-invalid={Boolean(fieldErrors.email) || undefined}
                aria-describedby={fieldErrors.email ? 'login-email-error' : undefined}
                onChange={(event) => {
                  setEmail(event.target.value);
                  if (fieldErrors.email) {
                    setFieldErrors((prev) => ({ ...prev, email: undefined }));
                  }
                }}
              />
              {fieldErrors.email && (
                <span id="login-email-error" className="cu-field-error" role="alert">
                  {fieldErrors.email}
                </span>
              )}
            </div>

            <div className="cu-field">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <label className="cu-label" htmlFor="login-password">
                  Password
                </label>
                <Link to="/forgot-password" className="cu-field-hint">
                  Forgot password?
                </Link>
              </div>
              <PasswordInput
                id="login-password"
                name="password"
                autoComplete="current-password"
                placeholder="Enter your password"
                value={password}
                disabled={isSubmitting}
                hasError={Boolean(fieldErrors.password)}
                aria-describedby={fieldErrors.password ? 'login-password-error' : undefined}
                onChange={(event) => {
                  setPassword(event.target.value);
                  if (fieldErrors.password) {
                    setFieldErrors((prev) => ({ ...prev, password: undefined }));
                  }
                }}
              />
              {fieldErrors.password && (
                <span id="login-password-error" className="cu-field-error" role="alert">
                  {fieldErrors.password}
                </span>
              )}
            </div>

            <button
              type="submit"
              className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
              disabled={isSubmitting}
            >
              {isSubmitting ? 'Signing in...' : 'Sign In'}
            </button>
          </form>

          <div className="cu-auth-footer">
            <span>Don&apos;t have an account?</span>{' '}
            <Link to="/register" state={location.state}>
              Create Account
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
