import { useContext, useId, useState, type FormEvent } from 'react';
import { AuthContext } from '../../../app/providers/authContext';
import { ApiClientError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { authApi } from '../../auth/api/authApi';

interface ChangePasswordCardProps {
  onClose?: () => void;
}

export function ChangePasswordCard({ onClose }: ChangePasswordCardProps = {}) {
  const auth = useContext(AuthContext);
  const currentId = useId();
  const nextId = useId();
  const confirmId = useId();

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError(null);
    setSuccess(null);

    if (!currentPassword) {
      setError('Current password is required.');
      return;
    }
    if (newPassword.length < 8) {
      setError('New password must be at least 8 characters.');
      return;
    }
    if (newPassword === currentPassword) {
      setError('New password must be different from your current password.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setError('New password and confirmation do not match.');
      return;
    }

    setSubmitting(true);
    try {
      const response = await authApi.changePassword(currentPassword, newPassword);
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      setSuccess(
        response.message ||
          'Password changed successfully. Please sign in again with your new password.',
      );
      auth?.clearSession();
      onClose?.();
    } catch (err) {
      if (err instanceof ApiClientError) {
        setError(err.message || 'Unable to change password.');
      } else if (err instanceof Error && err.message) {
        setError(err.message);
      } else {
        setError('Unable to change password.');
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <section className="cu-card" aria-label="Change password" style={{ marginTop: '1rem' }}>
      <div
        className="cu-panel-header"
        style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '0.75rem' }}
      >
        <h2 className="cu-panel-title">Change Password</h2>
        {onClose ? (
          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            onClick={onClose}
            disabled={submitting}
          >
            Close
          </button>
        ) : null}
      </div>
      <p className="cu-muted" style={{ marginTop: 0 }}>
        Updating your password revokes all active sessions across devices.
      </p>

      {success && <StatusNotice title="Password updated" message={success} />}
      {error && <StatusNotice title="Password change failed" message={error} tone="danger" />}

      <form onSubmit={(event) => void handleSubmit(event)} className="cu-stack">
        <div className="cu-field">
          <label htmlFor={currentId} className="cu-field-hint">
            Current password
          </label>
          <input
            id={currentId}
            type="password"
            className="cu-input"
            autoComplete="current-password"
            value={currentPassword}
            onChange={(event) => setCurrentPassword(event.target.value)}
            disabled={submitting}
          />
        </div>

        <div className="cu-field">
          <label htmlFor={nextId} className="cu-field-hint">
            New password
          </label>
          <input
            id={nextId}
            type="password"
            className="cu-input"
            autoComplete="new-password"
            value={newPassword}
            onChange={(event) => setNewPassword(event.target.value)}
            disabled={submitting}
          />
        </div>

        <div className="cu-field">
          <label htmlFor={confirmId} className="cu-field-hint">
            Confirm new password
          </label>
          <input
            id={confirmId}
            type="password"
            className="cu-input"
            autoComplete="new-password"
            value={confirmPassword}
            onChange={(event) => setConfirmPassword(event.target.value)}
            disabled={submitting}
          />
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem' }}>
          {onClose ? (
            <button
              type="button"
              className="cu-btn"
              onClick={onClose}
              disabled={submitting}
            >
              Cancel
            </button>
          ) : null}
          <button type="submit" className="cu-btn cu-btn--primary" disabled={submitting}>
            {submitting ? 'Updating...' : 'Update Password'}
          </button>
        </div>
      </form>
    </section>
  );
}
