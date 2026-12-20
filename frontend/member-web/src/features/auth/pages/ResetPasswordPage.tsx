import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { normalizeApiError } from '../../../shared/api/apiError';
import { BrandMarkIcon, CheckCircleIcon } from '../../../shared/components/Icons';
import { authApi } from '../api/authApi';
import { PasswordInput } from '../components/PasswordInput';
import {
  MAX_PASSWORD_BYTES,
  MIN_PASSWORD_LENGTH,
  getUtf8ByteLength,
} from '../utils/validation';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const rawToken = searchParams.get('token')?.trim() ?? '';

  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [fieldErrors, setFieldErrors] = useState<{ password?: string; confirm?: string }>({});
  const [status, setStatus] = useState<'idle' | 'submitting' | 'success' | 'error'>('idle');
  const [message, setMessage] = useState('');

  const passwordBytes = getUtf8ByteLength(newPassword);
  const passwordTooLong = passwordBytes > MAX_PASSWORD_BYTES;
  const passwordMeetsLength =
    newPassword.length >= MIN_PASSWORD_LENGTH && passwordBytes <= MAX_PASSWORD_BYTES;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const errors: { password?: string; confirm?: string } = {};

    if (!newPassword) {
      errors.password = 'New password is required.';
    } else if (newPassword.length < MIN_PASSWORD_LENGTH) {
      errors.password = `Password must be at least ${MIN_PASSWORD_LENGTH} characters.`;
    } else if (passwordBytes > MAX_PASSWORD_BYTES) {
      errors.password = `Password must not exceed ${MAX_PASSWORD_BYTES} UTF-8 bytes.`;
    }

    if (confirmPassword !== newPassword) {
      errors.confirm = 'Passwords do not match.';
    }

    setFieldErrors(errors);
    if (Object.keys(errors).length > 0 || !rawToken) {
      return;
    }

    setStatus('submitting');
    setMessage('');
    try {
      const res = await authApi.resetPassword(rawToken, newPassword);
      setStatus('success');
      setMessage(
        res.message || 'Password has been reset successfully. Please sign in with your new password.',
      );
      setNewPassword('');
      setConfirmPassword('');
    } catch (error) {
      const normalized = normalizeApiError(error);
      setStatus('error');
      setMessage(
        normalized.message ||
          'This password reset link is invalid, expired, or has already been used.',
      );
    }
  }

  return (
    <main className="cu-auth-page">
      <div className="cu-auth-split">
        <section className="cu-auth-form-pane" aria-labelledby="reset-password-heading">
          <div className="cu-auth-mobile-brand" style={{ display: 'block', marginBottom: '1rem' }}>
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>
          </div>

          <div className="cu-auth-header">
            <h1 id="reset-password-heading" className="cu-auth-title">
              Reset your password
            </h1>
            <p className="cu-auth-subtitle">
              Choose a strong new password for your CircleUp account.
            </p>
          </div>

          {!rawToken && (
            <>
              <div className="cu-notice cu-notice--danger" role="alert">
                <strong>Reset link required</strong>
                <p className="cu-notice-body">
                  Open the password reset link from your email, or request a new one below.
                </p>
              </div>
              <div style={{ marginTop: '1rem' }}>
                <Link
                  to="/forgot-password"
                  className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
                >
                  Request a new reset link
                </Link>
              </div>
            </>
          )}

          {rawToken && status === 'success' && (
            <div className="cu-notice cu-notice--success" role="status">
              <strong>
                <CheckCircleIcon
                  size={15}
                  style={{ verticalAlign: '-2px', marginRight: '6px' }}
                />
                Password reset
              </strong>
              <p className="cu-notice-body">{message}</p>
              <div style={{ marginTop: '1rem' }}>
                <Link to="/login" className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block">
                  Continue to Sign In
                </Link>
              </div>
            </div>
          )}

          {rawToken && status !== 'success' && (
            <>
              {status === 'error' && (
                <div className="cu-notice cu-notice--danger" role="alert">
                  <strong>Reset failed</strong>
                  <p className="cu-notice-body">{message}</p>
                  <p className="cu-notice-body" style={{ marginTop: '0.5rem' }}>
                    <Link to="/forgot-password">Request a new reset link</Link>
                  </p>
                </div>
              )}

              <form className="cu-form" onSubmit={handleSubmit} noValidate>
                <div className="cu-field">
                  <label className="cu-label" htmlFor="reset-new-password">
                    New password
                  </label>
                  <PasswordInput
                    id="reset-new-password"
                    name="newPassword"
                    autoComplete="new-password"
                    placeholder={`At least ${MIN_PASSWORD_LENGTH} characters`}
                    value={newPassword}
                    disabled={status === 'submitting'}
                    hasError={Boolean(fieldErrors.password) || passwordTooLong}
                    aria-describedby={
                      fieldErrors.password
                        ? 'reset-password-hint reset-password-error'
                        : 'reset-password-hint'
                    }
                    onChange={(event) => {
                      setNewPassword(event.target.value);
                      if (fieldErrors.password) {
                        setFieldErrors((prev) => ({ ...prev, password: undefined }));
                      }
                    }}
                  />
                  <div id="reset-password-hint" className="cu-password-guide">
                    <span
                      className={
                        passwordTooLong
                          ? 'cu-field-error'
                          : passwordMeetsLength
                            ? 'cu-password-guide-ok'
                            : undefined
                      }
                    >
                      {MIN_PASSWORD_LENGTH}–{MAX_PASSWORD_BYTES} characters (max{' '}
                      {MAX_PASSWORD_BYTES} UTF-8 bytes)
                    </span>
                    {newPassword.length > 0 && (
                      <span className={passwordTooLong ? 'cu-field-error' : 'cu-field-hint'}>
                        {passwordBytes}/{MAX_PASSWORD_BYTES} bytes
                      </span>
                    )}
                  </div>
                  {fieldErrors.password && (
                    <span id="reset-password-error" className="cu-field-error" role="alert">
                      {fieldErrors.password}
                    </span>
                  )}
                </div>

                <div className="cu-field">
                  <label className="cu-label" htmlFor="reset-confirm-password">
                    Confirm new password
                  </label>
                  <PasswordInput
                    id="reset-confirm-password"
                    name="confirmPassword"
                    autoComplete="new-password"
                    placeholder="Re-enter your new password"
                    value={confirmPassword}
                    disabled={status === 'submitting'}
                    hasError={Boolean(fieldErrors.confirm)}
                    aria-describedby={fieldErrors.confirm ? 'reset-confirm-error' : undefined}
                    onChange={(event) => {
                      setConfirmPassword(event.target.value);
                      if (fieldErrors.confirm) {
                        setFieldErrors((prev) => ({ ...prev, confirm: undefined }));
                      }
                    }}
                  />
                  {fieldErrors.confirm && (
                    <span id="reset-confirm-error" className="cu-field-error" role="alert">
                      {fieldErrors.confirm}
                    </span>
                  )}
                </div>

                <button
                  type="submit"
                  className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
                  disabled={status === 'submitting'}
                >
                  {status === 'submitting' ? 'Resetting password...' : 'Reset Password'}
                </button>
              </form>
            </>
          )}

          <div className="cu-auth-footer">
            <Link to="/login">Back to Sign In</Link>
          </div>
        </section>
      </div>
    </main>
  );
}
