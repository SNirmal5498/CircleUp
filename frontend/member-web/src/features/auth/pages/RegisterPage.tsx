import { useEffect, useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../app/providers/authContext';
import { normalizeApiError } from '../../../shared/api/apiError';
import {
  BrandMarkIcon,
  CalendarIcon,
  CheckCircleIcon,
  UsersIcon,
  WalletIcon,
} from '../../../shared/components/Icons';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { authApi } from '../api/authApi';
import { PasswordInput } from '../components/PasswordInput';
import {
  ADMIN_PORTAL_URL,
  MEMBER_HOME_PATH,
  isAdminRole,
  redirectToAdminPortal,
} from '../utils/roleRouting';
import {
  MAX_PASSWORD_BYTES,
  MIN_PASSWORD_LENGTH,
  getUtf8ByteLength,
  presentAuthError,
  resolveSafeRedirectPath,
  validateRegisterForm,
  type PresentedAuthError,
  type RegisterFormErrors,
} from '../utils/validation';

export function RegisterPage() {
  const { isAuthenticated, user, setSession } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const redirectTarget = resolveSafeRedirectPath(location.state, MEMBER_HOME_PATH);

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<RegisterFormErrors>({});
  const [apiError, setApiError] = useState<PresentedAuthError | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [registeredEmail, setRegisteredEmail] = useState<string | null>(null);
  const [resendState, setResendState] = useState<'idle' | 'sending' | 'sent' | 'error'>('idle');
  const [resendMessage, setResendMessage] = useState('');
  const [resendCooldown, setResendCooldown] = useState(0);

  useEffect(() => {
    if (resendCooldown <= 0) {
      return;
    }
    const timer = window.setTimeout(
      () => setResendCooldown((prev) => Math.max(0, prev - 1)),
      1000,
    );
    return () => window.clearTimeout(timer);
  }, [resendCooldown]);

  if (registeredEmail) {
    async function handleResend() {
      if (!registeredEmail || resendCooldown > 0) {
        return;
      }
      setResendState('sending');
      setResendMessage('');
      try {
        const res = await authApi.resendVerification(registeredEmail);
        setResendState('sent');
        setResendMessage(
          res.message ||
            'If an unverified account exists for this email, a verification link has been sent.',
        );
        setResendCooldown(30);
      } catch (err) {
        const normalized = normalizeApiError(err);
        setResendState('error');
        setResendMessage(
          normalized.message || 'Unable to resend verification email right now.',
        );
      }
    }

    return (
      <main className="cu-auth-page">
        <div className="cu-auth-split">
          <section className="cu-auth-form-pane" aria-labelledby="verify-notice-heading">
            <div className="cu-auth-header">
              <h1 id="verify-notice-heading" className="cu-auth-title">
                Check your email
              </h1>
              <p className="cu-auth-subtitle">
                We created your account and sent a verification link to{' '}
                <strong>{registeredEmail}</strong>.
              </p>
            </div>

            {resendState === 'sent' && (
              <div className="cu-notice cu-notice--success" role="status">
                <p className="cu-notice-body">{resendMessage}</p>
              </div>
            )}

            {resendState === 'error' && (
              <div className="cu-notice cu-notice--danger" role="alert">
                <p className="cu-notice-body">{resendMessage}</p>
              </div>
            )}

            <div className="cu-form" style={{ marginTop: '1rem' }}>
              <button
                type="button"
                className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
                onClick={() => navigate(redirectTarget, { replace: true })}
              >
                Continue to CircleUp
              </button>
              <button
                type="button"
                className="cu-btn cu-btn--lg cu-btn--block"
                disabled={resendState === 'sending' || resendCooldown > 0}
                onClick={handleResend}
              >
                {resendState === 'sending'
                  ? 'Sending...'
                  : resendCooldown > 0
                    ? `Resend available in ${resendCooldown}s`
                    : 'Resend verification email'}
              </button>
            </div>
          </section>
        </div>
      </main>
    );
  }

  if (isAuthenticated) {
    if (isAdminRole(user?.roles)) {
      redirectToAdminPortal(ADMIN_PORTAL_URL);
      return (
        <main className="cu-auth-page">
          <StatusNotice
            title="Redirecting to Admin Portal"
            message="Administrator accounts use the CircleUp Admin Portal."
          />
        </main>
      );
    }
    return <Navigate to={redirectTarget} replace />;
  }

  const passwordBytes = getUtf8ByteLength(password);
  const passwordTooLong = passwordBytes > MAX_PASSWORD_BYTES;
  const passwordMeetsLength =
    password.length >= MIN_PASSWORD_LENGTH && passwordBytes <= MAX_PASSWORD_BYTES;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setApiError(null);

    const validationErrors = validateRegisterForm(email, password, confirmPassword);
    setFieldErrors(validationErrors);
    if (Object.keys(validationErrors).length > 0) {
      return;
    }

    setIsSubmitting(true);
    try {
      const trimmedEmail = email.trim();
      const response = await authApi.register({
        email: trimmedEmail,
        password,
      });
      setSession({
        accessToken: response.accessToken,
        user: response.user,
      });
      setRegisteredEmail(response.user.email || trimmedEmail);
      setResendCooldown(30);
    } catch (error) {
      const presented = presentAuthError(error, 'register');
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
              <h2>Make your circle closer.</h2>
              <p>
                Create your account and start sharing plans, memories, and moments with your
                people.
              </p>
            </div>

            <div className="cu-auth-feature-list">
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <UsersIcon size={15} />
                </span>
                <span>Invite friends into calm, ad-free spaces</span>
              </div>
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <CalendarIcon size={15} />
                </span>
                <span>Turn group chats into real plans quickly</span>
              </div>
              <div className="cu-auth-feature-item">
                <span className="cu-auth-feature-icon">
                  <WalletIcon size={15} />
                </span>
                <span>Keep shared trip and dinner costs transparent</span>
              </div>
            </div>
          </div>

          <div className="cu-auth-showcase-footer">
            Free to join. Built for real friendships.
          </div>
        </aside>

        <section className="cu-auth-form-pane" aria-labelledby="register-heading">
          <div className="cu-auth-mobile-brand">
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>
          </div>

          <nav className="cu-auth-tabs" aria-label="Authentication mode">
            <Link to="/login" state={location.state} className="cu-auth-tab">
              Sign In
            </Link>
            <Link to="/register" state={location.state} className="cu-auth-tab cu-auth-tab--active">
              Sign Up
            </Link>
          </nav>

          <div className="cu-auth-header">
            <h1 id="register-heading" className="cu-auth-title">
              Create your account
            </h1>
            <p className="cu-auth-subtitle">
              Get started in under a minute.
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
              <label className="cu-label" htmlFor="register-email">
                Email address
              </label>
              <input
                id="register-email"
                name="email"
                type="email"
                autoComplete="email"
                className={fieldErrors.email ? 'cu-input cu-input--error' : 'cu-input'}
                placeholder="you@example.com"
                value={email}
                disabled={isSubmitting}
                aria-invalid={Boolean(fieldErrors.email) || undefined}
                aria-describedby={fieldErrors.email ? 'register-email-error' : undefined}
                onChange={(event) => {
                  setEmail(event.target.value);
                  if (fieldErrors.email) {
                    setFieldErrors((prev) => ({ ...prev, email: undefined }));
                  }
                }}
              />
              {fieldErrors.email && (
                <span id="register-email-error" className="cu-field-error" role="alert">
                  {fieldErrors.email}
                </span>
              )}
            </div>

            <div className="cu-field">
              <label className="cu-label" htmlFor="register-password">
                Password
              </label>
              <PasswordInput
                id="register-password"
                name="password"
                autoComplete="new-password"
                placeholder={`At least ${MIN_PASSWORD_LENGTH} characters`}
                value={password}
                disabled={isSubmitting}
                hasError={Boolean(fieldErrors.password) || passwordTooLong}
                aria-describedby={
                  fieldErrors.password
                    ? 'register-password-hint register-password-error'
                    : 'register-password-hint'
                }
                onChange={(event) => {
                  setPassword(event.target.value);
                  if (fieldErrors.password) {
                    setFieldErrors((prev) => ({ ...prev, password: undefined }));
                  }
                }}
              />
              <div id="register-password-hint" className="cu-password-guide">
                <span
                  className={
                    passwordTooLong
                      ? 'cu-field-error'
                      : passwordMeetsLength
                        ? 'cu-password-guide-ok'
                        : undefined
                  }
                >
                  {passwordMeetsLength && (
                    <CheckCircleIcon
                      size={13}
                      style={{ verticalAlign: '-2px', marginRight: '4px' }}
                    />
                  )}
                  {MIN_PASSWORD_LENGTH}–{MAX_PASSWORD_BYTES} characters (max {MAX_PASSWORD_BYTES}{' '}
                  UTF-8 bytes)
                </span>
                {password.length > 0 && (
                  <span className={passwordTooLong ? 'cu-field-error' : 'cu-field-hint'}>
                    {passwordBytes}/{MAX_PASSWORD_BYTES} bytes
                  </span>
                )}
              </div>
              {fieldErrors.password && (
                <span id="register-password-error" className="cu-field-error" role="alert">
                  {fieldErrors.password}
                </span>
              )}
            </div>

            <div className="cu-field">
              <label className="cu-label" htmlFor="register-confirm-password">
                Confirm password
              </label>
              <PasswordInput
                id="register-confirm-password"
                name="confirmPassword"
                autoComplete="new-password"
                placeholder="Re-enter your password"
                value={confirmPassword}
                disabled={isSubmitting}
                hasError={Boolean(fieldErrors.confirmPassword)}
                aria-describedby={
                  fieldErrors.confirmPassword ? 'register-confirm-password-error' : undefined
                }
                onChange={(event) => {
                  setConfirmPassword(event.target.value);
                  if (fieldErrors.confirmPassword) {
                    setFieldErrors((prev) => ({ ...prev, confirmPassword: undefined }));
                  }
                }}
              />
              {fieldErrors.confirmPassword && (
                <span id="register-confirm-password-error" className="cu-field-error" role="alert">
                  {fieldErrors.confirmPassword}
                </span>
              )}
            </div>

            <button
              type="submit"
              className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
              disabled={isSubmitting}
            >
              {isSubmitting ? 'Creating account...' : 'Create Account'}
            </button>
          </form>

          <div className="cu-auth-footer">
            <span>Already have an account?</span>{' '}
            <Link to="/login" state={location.state}>
              Sign In
            </Link>
          </div>
        </section>
      </div>
    </main>
  );
}
