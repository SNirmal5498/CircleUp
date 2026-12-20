import { useEffect, useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { normalizeApiError } from '../../../shared/api/apiError';
import { BrandMarkIcon } from '../../../shared/components/Icons';
import { authApi } from '../api/authApi';

const COOLDOWN_SECONDS = 30;
const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [fieldError, setFieldError] = useState('');
  const [status, setStatus] = useState<'idle' | 'submitting' | 'sent' | 'error'>('idle');
  const [message, setMessage] = useState('');
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    if (cooldown <= 0) {
      return;
    }
    const timer = window.setTimeout(() => setCooldown((prev) => Math.max(0, prev - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [cooldown]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = email.trim();
    if (!trimmed || !EMAIL_PATTERN.test(trimmed)) {
      setFieldError('Please enter a valid email address.');
      return;
    }
    if (cooldown > 0) {
      return;
    }

    setFieldError('');
    setStatus('submitting');
    setMessage('');
    try {
      const res = await authApi.forgotPassword(trimmed);
      setStatus('sent');
      setMessage(
        res.message ||
          'If an eligible account exists for this email, a password reset link has been sent.',
      );
      setCooldown(COOLDOWN_SECONDS);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setStatus('error');
      setMessage(
        normalized.message || 'Unable to process your request right now. Please try again later.',
      );
    }
  }

  return (
    <main className="cu-auth-page">
      <div className="cu-auth-split">
        <section className="cu-auth-form-pane" aria-labelledby="forgot-password-heading">
          <div className="cu-auth-mobile-brand" style={{ display: 'block', marginBottom: '1rem' }}>
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>
          </div>

          <div className="cu-auth-header">
            <h1 id="forgot-password-heading" className="cu-auth-title">
              Forgot your password?
            </h1>
            <p className="cu-auth-subtitle">
              Enter your email address and we&apos;ll send you a link to reset your password.
            </p>
          </div>

          {status === 'sent' && (
            <div className="cu-notice cu-notice--success" role="status">
              <strong>Check your email</strong>
              <p className="cu-notice-body">{message}</p>
            </div>
          )}

          {status === 'error' && (
            <div className="cu-notice cu-notice--danger" role="alert">
              <p className="cu-notice-body">{message}</p>
            </div>
          )}

          <form className="cu-form" onSubmit={handleSubmit} noValidate>
            <div className="cu-field">
              <label className="cu-label" htmlFor="forgot-email">
                Email address
              </label>
              <input
                id="forgot-email"
                name="email"
                type="email"
                autoComplete="email"
                className={fieldError ? 'cu-input cu-input--error' : 'cu-input'}
                placeholder="you@example.com"
                value={email}
                disabled={status === 'submitting'}
                aria-invalid={Boolean(fieldError) || undefined}
                aria-describedby={fieldError ? 'forgot-email-error' : undefined}
                onChange={(event) => {
                  setEmail(event.target.value);
                  if (fieldError) {
                    setFieldError('');
                  }
                }}
              />
              {fieldError && (
                <span id="forgot-email-error" className="cu-field-error" role="alert">
                  {fieldError}
                </span>
              )}
            </div>

            <button
              type="submit"
              className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
              disabled={status === 'submitting' || cooldown > 0}
            >
              {status === 'submitting'
                ? 'Sending reset link...'
                : cooldown > 0
                  ? `Resend available in ${cooldown}s`
                  : 'Send Reset Link'}
            </button>
          </form>

          <div className="cu-auth-footer">
            <Link to="/login">Back to Sign In</Link>
          </div>
        </section>
      </div>
    </main>
  );
}
