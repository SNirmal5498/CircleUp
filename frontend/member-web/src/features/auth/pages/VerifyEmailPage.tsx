import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { normalizeApiError } from '../../../shared/api/apiError';
import { BrandMarkIcon, CheckCircleIcon } from '../../../shared/components/Icons';
import { authApi } from '../api/authApi';

type VerifyState = 'missing_token' | 'verifying' | 'success' | 'error';

const RESEND_COOLDOWN_SECONDS = 30;

export function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const rawToken = searchParams.get('token')?.trim() ?? '';
  const submittedTokenRef = useRef<string | null>(null);
  const mountedRef = useRef(false);

  const [verifyState, setVerifyState] = useState<VerifyState>(
    rawToken ? 'verifying' : 'missing_token',
  );
  const [verifyMessage, setVerifyMessage] = useState<string>('');

  const [resendEmail, setResendEmail] = useState('');
  const [resendStatus, setResendStatus] = useState<'idle' | 'submitting' | 'sent' | 'error'>('idle');
  const [resendMessage, setResendMessage] = useState('');
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    if (!rawToken) {
      return;
    }
    if (submittedTokenRef.current === rawToken) {
      return;
    }
    submittedTokenRef.current = rawToken;

    authApi
      .verifyEmail(rawToken)
      .then((res) => {
        if (mountedRef.current) {
          setVerifyState('success');
          setVerifyMessage(res.message || 'Your email address has been verified.');
        }
      })
      .catch((error) => {
        if (mountedRef.current) {
          const normalized = normalizeApiError(error);
          setVerifyState('error');
          setVerifyMessage(
            normalized.message ||
              'This verification link is invalid, expired, or has already been used.',
          );
        }
      });
  }, [rawToken]);

  useEffect(() => {
    if (cooldown <= 0) {
      return;
    }
    const timer = window.setTimeout(() => setCooldown((prev) => Math.max(0, prev - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [cooldown]);

  async function handleResend(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = resendEmail.trim();
    if (!trimmed) {
      setResendStatus('error');
      setResendMessage('Please enter your email address.');
      return;
    }
    if (cooldown > 0) {
      return;
    }

    setResendStatus('submitting');
    setResendMessage('');
    try {
      const res = await authApi.resendVerification(trimmed);
      setResendStatus('sent');
      setResendMessage(
        res.message ||
          'If an unverified account exists for this email, a verification link has been sent.',
      );
      setCooldown(RESEND_COOLDOWN_SECONDS);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setResendStatus('error');
      setResendMessage(
        normalized.message || 'Unable to send verification email. Please try again later.',
      );
    }
  }

  return (
    <main className="cu-auth-page">
      <div className="cu-auth-split">
        <section className="cu-auth-form-pane" aria-labelledby="verify-email-heading">
          <div className="cu-auth-mobile-brand" style={{ display: 'block', marginBottom: '1rem' }}>
            <Link to="/login" className="cu-brand">
              <span className="cu-brand-mark">
                <BrandMarkIcon size={17} />
              </span>
              <span>CircleUp</span>
            </Link>
          </div>

          <div className="cu-auth-header">
            <h1 id="verify-email-heading" className="cu-auth-title">
              Email Verification
            </h1>
          </div>

          {verifyState === 'verifying' && (
            <div className="cu-notice" role="status">
              <strong>Verifying your email...</strong>
              <p className="cu-notice-body">Please wait while we confirm your verification link.</p>
            </div>
          )}

          {verifyState === 'success' && (
            <div className="cu-notice cu-notice--success" role="status">
              <strong>
                <CheckCircleIcon
                  size={15}
                  style={{ verticalAlign: '-2px', marginRight: '6px' }}
                />
                Email verified
              </strong>
              <p className="cu-notice-body">{verifyMessage}</p>
              <div style={{ marginTop: '1rem' }}>
                <Link to="/login" className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block">
                  Continue to Sign In
                </Link>
              </div>
            </div>
          )}

          {(verifyState === 'error' || verifyState === 'missing_token') && (
            <>
              <div
                className={
                  verifyState === 'error' ? 'cu-notice cu-notice--danger' : 'cu-notice'
                }
                role="alert"
              >
                <strong>
                  {verifyState === 'error'
                    ? 'Verification failed'
                    : 'Verification link required'}
                </strong>
                <p className="cu-notice-body">
                  {verifyState === 'error'
                    ? verifyMessage
                    : 'Open the verification link from your email, or request a new one below.'}
                </p>
              </div>

              <form className="cu-form" onSubmit={handleResend} noValidate style={{ marginTop: '1rem' }}>
                <div className="cu-field">
                  <label className="cu-label" htmlFor="resend-email">
                    Email address
                  </label>
                  <input
                    id="resend-email"
                    name="email"
                    type="email"
                    autoComplete="email"
                    className="cu-input"
                    placeholder="you@example.com"
                    value={resendEmail}
                    disabled={resendStatus === 'submitting'}
                    onChange={(event) => {
                      setResendEmail(event.target.value);
                      if (resendStatus === 'error') {
                        setResendStatus('idle');
                        setResendMessage('');
                      }
                    }}
                  />
                </div>

                {resendStatus === 'sent' && (
                  <div className="cu-notice cu-notice--success" role="status">
                    <p className="cu-notice-body">{resendMessage}</p>
                  </div>
                )}

                {resendStatus === 'error' && (
                  <div className="cu-notice cu-notice--danger" role="alert">
                    <p className="cu-notice-body">{resendMessage}</p>
                  </div>
                )}

                <button
                  type="submit"
                  className="cu-btn cu-btn--primary cu-btn--lg cu-btn--block"
                  disabled={resendStatus === 'submitting' || cooldown > 0}
                >
                  {resendStatus === 'submitting'
                    ? 'Sending...'
                    : cooldown > 0
                      ? `Resend available in ${cooldown}s`
                      : 'Resend Verification Email'}
                </button>
              </form>

              <div className="cu-auth-footer">
                <Link to="/login">Back to Sign In</Link>
              </div>
            </>
          )}
        </section>
      </div>
    </main>
  );
}
