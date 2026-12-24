import { useCallback, useEffect, useState } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { adminReportsApi } from '../api/adminReportsApi';
import {
  REPORT_STATUS_LABELS,
  REPORT_STATUS_OPTIONS,
  REPORT_TARGET_OPTIONS,
  type PageResponse,
  type ReportResponse,
  type ReportStatus,
  type ReportTargetType,
} from '../types/reportTypes';

const PAGE_SIZE = 15;

function statusBadgeClass(status: ReportStatus): string {
  switch (status) {
    case 'RESOLVED':
      return 'cu-badge cu-badge--success';
    case 'REJECTED':
      return 'cu-badge cu-badge--danger';
    case 'UNDER_REVIEW':
      return 'cu-badge cu-badge--warning';
    default:
      return 'cu-badge';
  }
}

function formatDate(iso: string): string {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? iso : d.toLocaleString();
}

function describeError(error: unknown, fallback: string): string {
  const status = normalizeApiError(error).status;
  if (status === 403) return 'Administrator privileges are required to access moderation reports.';
  if (status === 401) return 'Your session expired. Please sign in again.';
  if (status === 409) return 'This report has already transitioned and cannot accept that action.';
  return fallback;
}

export function AdminReportsPage() {
  const [statusFilter, setStatusFilter] = useState<'' | ReportStatus>('');
  const [targetFilter, setTargetFilter] = useState<'' | ReportTargetType>('');
  const [page, setPage] = useState(0);

  const [queue, setQueue] = useState<PageResponse<ReportResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [selected, setSelected] = useState<ReportResponse | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [actionBusy, setActionBusy] = useState(false);
  const [actionFeedback, setActionFeedback] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const [pendingDecision, setPendingDecision] = useState<'RESOLVED' | 'REJECTED' | null>(null);
  const [resolutionNote, setResolutionNote] = useState('');

  const fetchQueue = useCallback(async () => {
    const data = await adminReportsApi.listQueue({
      status: statusFilter || undefined,
      targetType: targetFilter || undefined,
      page,
      size: PAGE_SIZE,
    });
    return data;
  }, [statusFilter, targetFilter, page]);

  const loadQueue = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await fetchQueue();
      setQueue(data);
    } catch (err) {
      setError(describeError(err, 'Unable to load the moderation queue.'));
    } finally {
      setLoading(false);
    }
  }, [fetchQueue]);

  useEffect(() => {
    let active = true;
    fetchQueue()
      .then((data) => {
        if (active) {
          setQueue(data);
          setError(null);
        }
      })
      .catch((err) => {
        if (active) {
          setError(describeError(err, 'Unable to load the moderation queue.'));
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [fetchQueue]);

  async function openDetails(reportId: string) {
    setDetailLoading(true);
    setActionError(null);
    setActionFeedback(null);
    setPendingDecision(null);
    setResolutionNote('');
    try {
      const detail = await adminReportsApi.getReport(reportId);
      setSelected(detail);
    } catch (err) {
      setActionError(describeError(err, 'Unable to load report details.'));
    } finally {
      setDetailLoading(false);
    }
  }

  async function handleStartReview() {
    if (!selected || actionBusy) return;
    setActionBusy(true);
    setActionError(null);
    setActionFeedback(null);
    try {
      const updated = await adminReportsApi.startReview(selected.id);
      setSelected(updated);
      setActionFeedback('Report moved to Under Review.');
      await loadQueue();
    } catch (err) {
      setActionError(describeError(err, 'Could not start review.'));
    } finally {
      setActionBusy(false);
    }
  }

  async function handleConfirmDecision() {
    if (!selected || !pendingDecision || actionBusy) return;
    const note = resolutionNote.trim();
    if (!note) {
      setActionError('A resolution note is required to complete this decision.');
      return;
    }
    setActionBusy(true);
    setActionError(null);
    setActionFeedback(null);
    try {
      const updated = await adminReportsApi.decideReport(selected.id, {
        decision: pendingDecision,
        resolutionNote: note,
      });
      setSelected(updated);
      setPendingDecision(null);
      setResolutionNote('');
      setActionFeedback(`Report marked as ${REPORT_STATUS_LABELS[updated.status]}.`);
      await loadQueue();
    } catch (err) {
      setActionError(describeError(err, 'Could not save moderation decision.'));
    } finally {
      setActionBusy(false);
    }
  }

  const isTerminal = selected?.status === 'RESOLVED' || selected?.status === 'REJECTED';

  return (
    <section className="cu-stack" aria-labelledby="admin-reports-heading">
      <header className="cu-page-header">
        <div>
          <h1 id="admin-reports-heading" className="cu-page-title">
            Moderation Reports
          </h1>
          <p className="cu-page-subtitle">
            Review member reports, record moderation decisions, and inspect audit history.
          </p>
        </div>
      </header>

      <div
        className="cu-card"
        style={{ padding: '16px 20px', display: 'flex', gap: '12px', flexWrap: 'wrap', alignItems: 'flex-end' }}
      >
        <div className="cu-field" style={{ minWidth: '180px' }}>
          <label htmlFor="filter-status" className="cu-label">
            Status
          </label>
          <select
            id="filter-status"
            className="cu-input"
            value={statusFilter}
            onChange={(e) => {
              setPage(0);
              setStatusFilter(e.target.value as '' | ReportStatus);
            }}
          >
            {REPORT_STATUS_OPTIONS.map((opt) => (
              <option key={opt.value || 'ALL'} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </div>

        <div className="cu-field" style={{ minWidth: '180px' }}>
          <label htmlFor="filter-target" className="cu-label">
            Target type
          </label>
          <select
            id="filter-target"
            className="cu-input"
            value={targetFilter}
            onChange={(e) => {
              setPage(0);
              setTargetFilter(e.target.value as '' | ReportTargetType);
            }}
          >
            {REPORT_TARGET_OPTIONS.map((opt) => (
              <option key={opt.value || 'ALL'} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </div>

        <button
          type="button"
          className="cu-btn cu-btn--sm"
          onClick={() => void loadQueue()}
          disabled={loading}
        >
          Refresh
        </button>
      </div>

      {loading && <StatusNotice title="Loading moderation queue" message="Fetching reports..." />}

      {!loading && error && (
        <StatusNotice tone="danger" title="Moderation queue unavailable" message={error} />
      )}

      {!loading && !error && queue && queue.content.length === 0 && (
        <StatusNotice
          title="No reports match your filters"
          message="Adjust filters or refresh to check for newly submitted reports."
        />
      )}

      {!loading && !error && queue && queue.content.length > 0 && (
        <div className="cu-card" style={{ padding: '20px' }}>
          <div className="cu-stack">
            {queue.content.map((report) => (
              <article
                key={report.id}
                style={{
                  border:
                    selected?.id === report.id
                      ? '1px solid var(--cu-primary, #0F3D3E)'
                      : '1px solid var(--cu-border, #E1E8E6)',
                  borderRadius: '10px',
                  padding: '14px 16px',
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: '12px',
                  flexWrap: 'wrap',
                }}
              >
                <div>
                  <div style={{ display: 'flex', gap: '8px', alignItems: 'center', flexWrap: 'wrap' }}>
                    <strong>
                      {report.targetType} · {report.reason.replaceAll('_', ' ')}
                    </strong>
                    <span className={statusBadgeClass(report.status)}>
                      {REPORT_STATUS_LABELS[report.status]}
                    </span>
                  </div>
                  <p className="cu-muted" style={{ margin: '4px 0 0', fontSize: '0.85rem' }}>
                    Ref: {report.id.slice(0, 8)} · Reporter: {report.reporterUserId.slice(0, 8)} ·
                    Target: {report.targetId.slice(0, 8)} · {formatDate(report.createdAt)}
                  </p>
                </div>
                <button
                  type="button"
                  className="cu-btn cu-btn--sm"
                  onClick={() => void openDetails(report.id)}
                >
                  View details
                </button>
              </article>
            ))}
          </div>

          {queue.totalPages > 1 && (
            <div
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                marginTop: '16px',
              }}
            >
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                disabled={queue.first || loading}
                onClick={() => setPage((p) => Math.max(0, p - 1))}
              >
                Previous
              </button>
              <span className="cu-muted" style={{ fontSize: '0.85rem' }}>
                Page {queue.page + 1} of {queue.totalPages} ({queue.totalElements} total)
              </span>
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                disabled={queue.last || loading}
                onClick={() => setPage((p) => p + 1)}
              >
                Next
              </button>
            </div>
          )}
        </div>
      )}

      {detailLoading && (
        <StatusNotice title="Loading report details" message="Fetching moderation record..." />
      )}

      {!detailLoading && selected && (
        <div className="cu-card" style={{ padding: '24px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px' }}>
            <h2 className="cu-section-title" style={{ margin: 0 }}>
              Report {selected.id.slice(0, 8)}
            </h2>
            <span className={statusBadgeClass(selected.status)}>
              {REPORT_STATUS_LABELS[selected.status]}
            </span>
          </div>

          <p className="cu-muted" style={{ fontSize: '0.88rem', marginTop: '8px' }}>
            Reporter: {selected.reporterUserId} · Target: {selected.targetType} ({selected.targetId})
          </p>
          {selected.description && <p style={{ marginTop: '8px' }}>{selected.description}</p>}
          {selected.resolutionNote && (
            <p className="cu-muted" style={{ marginTop: '8px' }}>
              Resolution note: {selected.resolutionNote}
            </p>
          )}

          {actionError && (
            <div style={{ marginTop: '12px' }}>
              <StatusNotice tone="danger" title="Action failed" message={actionError} />
            </div>
          )}
          {actionFeedback && (
            <div style={{ marginTop: '12px' }}>
              <StatusNotice tone="neutral" title="Updated" message={actionFeedback} />
            </div>
          )}

          {!isTerminal && (
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', marginTop: '16px' }}>
              {selected.status === 'PENDING' && (
                <button
                  type="button"
                  className="cu-btn cu-btn--sm"
                  disabled={actionBusy}
                  onClick={() => void handleStartReview()}
                >
                  {actionBusy ? 'Working...' : 'Start Review'}
                </button>
              )}
              <button
                type="button"
                className="cu-btn cu-btn--primary cu-btn--sm"
                disabled={actionBusy}
                onClick={() => {
                  setActionError(null);
                  setPendingDecision('RESOLVED');
                }}
              >
                Resolve
              </button>
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                disabled={actionBusy}
                onClick={() => {
                  setActionError(null);
                  setPendingDecision('REJECTED');
                }}
              >
                Reject
              </button>
            </div>
          )}

          {pendingDecision && (
            <div
              role="dialog"
              aria-label={`Confirm ${pendingDecision}`}
              style={{
                marginTop: '16px',
                padding: '16px',
                border: '1px solid var(--cu-border, #E1E8E6)',
                borderRadius: '10px',
              }}
            >
              <p style={{ marginTop: 0 }}>
                <strong>Confirm decision: {REPORT_STATUS_LABELS[pendingDecision]}</strong>
              </p>
              <label htmlFor="resolution-note" className="cu-label">
                Resolution note (required)
              </label>
              <textarea
                id="resolution-note"
                className="cu-input"
                style={{ minHeight: '84px', resize: 'vertical', marginTop: '6px' }}
                maxLength={1000}
                value={resolutionNote}
                onChange={(e) => setResolutionNote(e.target.value)}
                placeholder="Explain the moderation decision for the audit log."
              />
              <div style={{ display: 'flex', gap: '8px', marginTop: '12px' }}>
                <button
                  type="button"
                  className="cu-btn cu-btn--primary cu-btn--sm"
                  disabled={actionBusy}
                  onClick={() => void handleConfirmDecision()}
                >
                  {actionBusy ? 'Saving...' : 'Confirm Decision'}
                </button>
                <button
                  type="button"
                  className="cu-btn cu-btn--sm"
                  disabled={actionBusy}
                  onClick={() => {
                    setPendingDecision(null);
                    setResolutionNote('');
                  }}
                >
                  Cancel
                </button>
              </div>
            </div>
          )}

          <div style={{ marginTop: '20px' }}>
            <h3 style={{ margin: '0 0 8px', fontSize: '0.95rem' }}>Audit History</h3>
            {(!selected.moderationActions || selected.moderationActions.length === 0) ? (
              <p className="cu-muted" style={{ fontSize: '0.88rem' }}>
                No moderation actions recorded yet.
              </p>
            ) : (
              <ul style={{ listStyle: 'none', padding: 0, margin: 0 }} className="cu-stack">
                {selected.moderationActions.map((act) => (
                  <li
                    key={act.id}
                    style={{
                      border: '1px solid var(--cu-border, #E1E8E6)',
                      borderRadius: '8px',
                      padding: '10px 12px',
                      fontSize: '0.88rem',
                    }}
                  >
                    <strong>{act.actionType}</strong> ({act.fromStatus ?? 'NONE'} → {act.toStatus})
                    <div className="cu-muted">
                      Actor: {act.actorUserId.slice(0, 8)} · {formatDate(act.createdAt)}
                    </div>
                    {act.note && <div style={{ marginTop: '4px' }}>{act.note}</div>}
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </section>
  );
}
