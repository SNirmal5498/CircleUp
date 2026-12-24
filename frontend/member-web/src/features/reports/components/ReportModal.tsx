import { useEffect, useState, type FormEvent } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { CloseIcon, FlagIcon } from '../../../shared/components/Icons';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { reportsApi } from '../api/reportsApi';
import {
  REPORT_REASON_OPTIONS,
  type ReportReason,
  type ReportResponse,
  type ReportTargetType,
} from '../types/reportTypes';

const MAX_DESCRIPTION_LENGTH = 1000;

export interface ReportModalProps {
  targetType: ReportTargetType;
  targetId: string;
  targetLabel: string;
  onClose: () => void;
  onSubmitted?: (report: ReportResponse) => void;
}

function describeSubmitError(error: unknown): string {
  const status = normalizeApiError(error).status;
  if (status === 401) {
    return 'Please sign in again to submit a report.';
  }
  if (status === 409) {
    return 'You already have an open report for this target.';
  }
  if (status === 429) {
    return 'You have submitted too many reports recently. Please wait a minute and try again.';
  }
  if (status === 400) {
    return 'Please check the selected reason and details and try again.';
  }
  return 'Could not submit your report right now. Please try again.';
}

export function ReportModal({
  targetType,
  targetId,
  targetLabel,
  onClose,
  onSubmitted,
}: ReportModalProps) {
  const [reason, setReason] = useState<ReportReason>('SPAM');
  const [description, setDescription] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const [submitted, setSubmitted] = useState(false);

  const isGroup = targetType === 'GROUP';
  const heading = isGroup ? 'Report Group' : 'Report User';
  const typeLabel = isGroup ? 'group' : 'member';

  useEffect(() => {
    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !submitting) {
        onClose();
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [onClose, submitting]);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting || submitted) {
      return;
    }

    setSubmitError(null);
    if (description.length > MAX_DESCRIPTION_LENGTH) {
      setSubmitError(`Details must not exceed ${MAX_DESCRIPTION_LENGTH} characters.`);
      return;
    }

    setSubmitting(true);
    try {
      const created = await reportsApi.createReport({
        targetType,
        targetId,
        reason,
        description: description.trim() || undefined,
      });
      setSubmitted(true);
      onSubmitted?.(created);
    } catch (error) {
      setSubmitError(describeSubmitError(error));
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="report-modal-title"
      onClick={(event) => {
        if (event.target === event.currentTarget && !submitting) {
          onClose();
        }
      }}
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 1000,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: '1rem',
        backgroundColor: 'rgba(15, 23, 42, 0.55)',
        backdropFilter: 'blur(2px)',
      }}
    >
      <div
        className="cu-card"
        style={{
          width: '100%',
          maxWidth: '480px',
          padding: '24px',
          maxHeight: '90vh',
          overflowY: 'auto',
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'flex-start',
            justifyContent: 'space-between',
            gap: '12px',
            marginBottom: '16px',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <FlagIcon size={18} />
            <div>
              <h2
                id="report-modal-title"
                className="cu-section-title"
                style={{ margin: 0, fontSize: '1.15rem' }}
              >
                {heading}
              </h2>
              <p className="cu-muted" style={{ margin: '2px 0 0', fontSize: '0.88rem' }}>
                Reporting {typeLabel}: <strong>{targetLabel}</strong>
              </p>
            </div>
          </div>

          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            aria-label="Close report dialog"
            onClick={onClose}
            disabled={submitting}
          >
            <CloseIcon size={16} />
          </button>
        </div>

        {submitted ? (
          <div className="cu-stack">
            <StatusNotice
              tone="neutral"
              title="Report submitted"
              message={`Thank you. Your report for ${targetLabel} has been submitted for moderation review. You can track its status on the My Reports page.`}
            />
            <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
              <button type="button" className="cu-btn cu-btn--primary" onClick={onClose}>
                Done
              </button>
            </div>
          </div>
        ) : (
          <form onSubmit={(event) => void handleSubmit(event)} className="cu-stack" noValidate>
            {submitError ? (
              <StatusNotice tone="danger" title="Report not submitted" message={submitError} />
            ) : null}

            <div className="cu-field">
              <label htmlFor="report-modal-reason" className="cu-label">
                Reason
              </label>
              <select
                id="report-modal-reason"
                className="cu-input"
                value={reason}
                disabled={submitting}
                onChange={(event) => setReason(event.target.value as ReportReason)}
              >
                {REPORT_REASON_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div className="cu-field">
              <label htmlFor="report-modal-description" className="cu-label">
                Details (optional)
              </label>
              <textarea
                id="report-modal-description"
                className="cu-input"
                style={{ minHeight: '96px', resize: 'vertical' }}
                maxLength={MAX_DESCRIPTION_LENGTH}
                disabled={submitting}
                placeholder="Share brief context to help our moderation team review this report."
                value={description}
                onChange={(event) => setDescription(event.target.value)}
              />
              <span className="cu-muted" style={{ fontSize: '0.8rem', textAlign: 'right' }}>
                {description.length}/{MAX_DESCRIPTION_LENGTH}
              </span>
            </div>

            <div
              style={{
                display: 'flex',
                justifyContent: 'flex-end',
                gap: '8px',
                flexWrap: 'wrap',
              }}
            >
              <button
                type="button"
                className="cu-btn cu-btn--ghost"
                onClick={onClose}
                disabled={submitting}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="cu-btn cu-btn--primary"
                disabled={submitting}
              >
                {submitting ? 'Submitting...' : 'Submit Report'}
              </button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
