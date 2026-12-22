import { useState, type FormEvent } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../../../app/providers/authContext';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { authApi } from '../api/authApi';
import { AuthSplitShell } from '../components/AuthSplitShell';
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

function getPasswordStrength(password: string): { score: number; label: string; cls: string } {
  if (!password) {
    return { score: 0, label: '', cls: '' };
  }
  let score = 0;
  if (password.length >= MIN_PASSWORD_LENGTH) score += 1;
  if (/[A-Z]/.test(password) && /[a-z]/.test(password)) score += 1;
  if (/\d/.test(password)) score += 1;
  if (/[^A-Za-z0-9]/.test(password)) score += 1;
  if (score <= 1) return { score: 1, label: 'Weak', cls: 'cu-strength-bar--weak' };
  if (score <= 2) return { score: 2, label: 'Fair', cls: 'cu-strength-bar--fair' };
  return { score: score >= 4 ? 3 : 2, label: score >= 4 ? 'Strong' : 'Good', cls: 'cu-strength-bar--strong' };
}

export function RegisterPage() {
  const { isAuthenticated, user, setSession } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const redirectTarget = resolveSafeRedirectPath(location.state, MEMBER_HOME_PATH);

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<RegisterFormErrors>({});
  const [apiError, setApiError] = useState<PresentedAuthError | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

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
  const strength = getPasswordStrength(password);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setApiError(null);

    const validationErrors = validateRegisterForm(email, password, confirmPassword, fullName);
    setFieldErrors(validationErrors);
    if (Object.keys(validationErrors).length > 0) {
      return;
    }

    setIsSubmitting(true);
    try {
      const response = await authApi.register({
        fullName: fullName.trim(),
        email: email.trim(),
        password,
      });
      setSession({
        accessToken: response.accessToken,
        user: response.user,
      });
      navigate(redirectTarget, { replace: true });
    } catch (error) {
      const presented = presentAuthError(error, 'register');
      setApiError(presented);
      if (Object.keys(presented.fieldErrors).length > 0) {
        setFieldErrors((prev) => ({
          ...prev,
          fullName: presented.fieldErrors.fullName ?? prev.fullName,
          email: presented.fieldErrors.email ?? prev.email,
          password: presented.fieldErrors.password ?? prev.password,
        }));
      }
    } finally {
      setIsSubmitting(false);
    }
  }

  return (
    <AuthSplitShell headingId="register-heading">
      <div className="cu-auth-header">
        <h1 id="register-heading" className="cu-auth-title">
          Create your account
        </h1>
        <p className="cu-auth-subtitle">Get started in under a minute.</p>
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
          <label className="cu-label" htmlFor="register-full-name">
            Full name
          </label>
          <input
            id="register-full-name"
            name="fullName"
            type="text"
            autoComplete="name"
            maxLength={120}
            className={fieldErrors.fullName ? 'cu-input cu-input--error' : 'cu-input'}
            placeholder="Your full name"
            value={fullName}
            disabled={isSubmitting}
            aria-invalid={Boolean(fieldErrors.fullName) || undefined}
            aria-describedby={fieldErrors.fullName ? 'register-full-name-error' : undefined}
            onChange={(event) => {
              setFullName(event.target.value);
              if (fieldErrors.fullName) {
                setFieldErrors((prev) => ({ ...prev, fullName: undefined }));
              }
            }}
          />
          {fieldErrors.fullName && (
            <span id="register-full-name-error" className="cu-field-error" role="alert">
              {fieldErrors.fullName}
            </span>
          )}
        </div>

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
          {password.length > 0 ? (
            <div id="register-password-hint" className="cu-strength-meter">
              <div className="cu-strength-bars" aria-hidden="true">
                {[1, 2, 3].map((step) => (
                  <span
                    key={step}
                    className={`cu-strength-bar${step <= strength.score ? ` ${strength.cls}` : ''}`}
                  />
                ))}
              </div>
              <span>{passwordTooLong ? 'Too long' : strength.label}</span>
            </div>
          ) : (
            <span id="register-password-hint" className="cu-field-hint">
              {MIN_PASSWORD_LENGTH}–{MAX_PASSWORD_BYTES} characters
            </span>
          )}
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
    </AuthSplitShell>
  );
}
