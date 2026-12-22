import { useEffect, useState } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { CheckCircleIcon, MailIcon } from '../../../shared/components/Icons';
import { authApi } from '../../auth/api/authApi';

interface EmailVerificationNoticeProps {
  email: string;
}

const RESEND_COOLDOWN_SECONDS = 60;

/**
 * Displays the authenticated user's email verification status from Auth Service
 * inside the Profile page, with a non-blocking reminder and resend cooldown.
 */
export function EmailVerificationNotice({ email }: EmailVerificationNoticeProps) {
  const [verified, setVerified] = useState<boolean | null>(null);
  const [sending, setSending] = useState(false);
  const [cooldown, setCooldown] = useState(0);
  const [feedback, setFeedback] = useState<{ tone: 'success' | 'danger'; message: string } | null>(
    null,
  );

  useEffect(() => {
    let cancelled = false;
    authApi
      .getCurrentUser()
      .then((me) => {
        if (!cancelled && typeof me.emailVerified === 'boolean') {
          setVerified(me.emailVerified);
        }
      })
      .catch(() => {
        // Keep notice hidden if status check fails transiently
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (cooldown <= 0) {
      return;
    }
    const timer = window.setTimeout(() => setCooldown((prev) => Math.max(0, prev - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [cooldown]);

  if (verified === null) {
    return null;
  }

  if (verified) {
    return (
      <section
        className="cu-notice cu-notice--success"
        role="status"
        aria-label="Email verification status"
        style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', marginBottom: '1rem' }}
      >
        <CheckCircleIcon size={16} aria-hidden="true" />
        <span>
          <strong>Email Verified</strong> — Your email address is confirmed.
        </span>
      </section>
    );
  }

  async function handleResend() {
    if (!email.trim() || sending || cooldown > 0) {
      return;
    }
    setSending(true);
    setFeedback(null);
    try {
      const response = await authApi.resendVerification(email.trim());
      setFeedback({
        tone: 'success',
        message:
          response.message ||
          'If an unverified account exists for this email, a verification link has been sent.',
      });
      setCooldown(RESEND_COOLDOWN_SECONDS);
    } catch (error) {
      const normalized = normalizeApiError(error);
      setFeedback({
        tone: 'danger',
        message: normalized.message || 'Unable to resend verification email right now.',
      });
    } finally {
      setSending(false);
    }
  }

  return (
    <section
      className="cu-notice cu-notice--warning"
      role="status"
      aria-label="Email verification reminder"
      style={{ marginBottom: '1rem' }}
    >
      <div
        style={{
          display: 'flex',
          flexWrap: 'wrap',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: '0.75rem',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
          <MailIcon size={16} aria-hidden="true" />
          <p className="cu-notice-body" style={{ margin: 0 }}>
            Your email is not verified. Please verify your email to secure your account.
          </p>
        </div>
        <button
          type="button"
          className="cu-btn cu-btn--sm"
          disabled={sending || cooldown > 0}
          onClick={() => void handleResend()}
        >
          {sending
            ? 'Sending...'
            : cooldown > 0
              ? `Resend in ${cooldown}s`
              : 'Resend Verification Email'}
        </button>
      </div>
      {feedback ? (
        <p
          className="cu-notice-body"
          role={feedback.tone === 'danger' ? 'alert' : 'status'}
          style={{ marginTop: '0.5rem', marginBottom: 0, fontWeight: 500 }}
        >
          {feedback.message}
        </p>
      ) : null}
    </section>
  );
}
