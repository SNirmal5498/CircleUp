import { useCallback, useEffect, useState } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { reportsApi } from '../api/reportsApi';
import {
  REPORT_REASON_OPTIONS,
  REPORT_STATUS_LABELS,
  type PageResponse,
  type ReportReason,
  type ReportResponse,
  type ReportStatus,
  type ReportTargetType,
} from '../types/reportTypes';

const PAGE_SIZE = 10;

const REASON_LABELS: Record<ReportReason, string> = REPORT_REASON_OPTIONS.reduce(
  (acc, option) => {
    acc[option.value] = option.label;
    return acc;
  },
  {} as Record<ReportReason, string>,
);

function formatTargetType(targetType: ReportTargetType): string {
  return targetType === 'GROUP' ? 'Group' : 'User';
}

function formatReason(reason: ReportReason): string {
  return REASON_LABELS[reason] ?? reason.replaceAll('_', ' ');
}

function formatStatusClass(status: ReportStatus): string {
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
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString();
}

export function ReportsPage() {
  const [page, setPage] = useState(0);
  const [history, setHistory] = useState<PageResponse<ReportResponse> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const loadReports = useCallback(async (targetPage: number) => {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await reportsApi.listMyReports(targetPage, PAGE_SIZE);
      setHistory(data);
    } catch (error) {
      if (normalizeApiError(error).status === 401) {
        setLoadError('Your session has expired. Please sign in again.');
      } else {
        setLoadError('Unable to load your submitted reports right now.');
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    reportsApi
      .listMyReports(page, PAGE_SIZE)
      .then((data) => {
        if (active) {
          setHistory(data);
          setLoadError(null);
        }
      })
      .catch((error) => {
        if (active) {
          if (normalizeApiError(error).status === 401) {
            setLoadError('Your session has expired. Please sign in again.');
          } else {
            setLoadError('Unable to load your submitted reports right now.');
          }
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [page]);

  return (
    <section className="cu-stack" aria-labelledby="reports-heading">
      <header className="cu-page-header">
        <div>
          <h1 id="reports-heading" className="cu-page-title">
            My Reports
          </h1>
          <p className="cu-page-subtitle">
            Track the status of reports you have submitted from a group or member row.
          </p>
        </div>
      </header>

      <div className="cu-card" style={{ padding: '24px' }}>
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            gap: '12px',
            marginBottom: '16px',
            flexWrap: 'wrap',
          }}
        >
          <h2 className="cu-section-title" style={{ margin: 0 }}>
            Submitted reports
          </h2>
          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            onClick={() => void loadReports(page)}
            disabled={loading}
          >
            Refresh
          </button>
        </div>

        {loading && (
          <StatusNotice
            title="Loading reports"
            message="Fetching your submitted reports..."
          />
        )}

        {!loading && loadError && (
          <StatusNotice
            tone="danger"
            title="Could not load reports"
            message={loadError}
          />
        )}

        {!loading && !loadError && history && history.content.length === 0 && (
          <StatusNotice
            title="No reports yet"
            message="When you report a group or member from its page, it will appear here with its review status."
          />
        )}

        {!loading && !loadError && history && history.content.length > 0 && (
          <>
            <div className="cu-stack">
              {history.content.map((report) => (
                <article
                  key={report.id}
                  style={{
                    border: '1px solid var(--cu-color-border, #2A3533)',
                    borderRadius: '10px',
                    padding: '14px 16px',
                  }}
                >
                  <div
                    style={{
                      display: 'flex',
                      justifyContent: 'space-between',
                      alignItems: 'center',
                      gap: '8px',
                      flexWrap: 'wrap',
                    }}
                  >
                    <strong>
                      {formatTargetType(report.targetType)} · {formatReason(report.reason)}
                    </strong>
                    <span className={formatStatusClass(report.status)}>
                      {REPORT_STATUS_LABELS[report.status]}
                    </span>
                  </div>
                  <p className="cu-muted" style={{ margin: '6px 0 0', fontSize: '0.85rem' }}>
                    Submitted {formatDate(report.createdAt)}
                  </p>
                  {report.description && (
                    <p style={{ margin: '8px 0 0', fontSize: '0.92rem' }}>
                      {report.description}
                    </p>
                  )}
                  {report.resolutionNote && (
                    <p className="cu-muted" style={{ margin: '8px 0 0', fontSize: '0.85rem' }}>
                      Resolution note: {report.resolutionNote}
                    </p>
                  )}
                </article>
              ))}
            </div>

            {history.totalPages > 1 && (
              <div
                style={{
                  display: 'flex',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  marginTop: '16px',
                  gap: '12px',
                  flexWrap: 'wrap',
                }}
              >
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  disabled={history.first || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Previous
                </button>
                <span className="cu-muted" style={{ fontSize: '0.85rem' }}>
                  Page {history.page + 1} of {history.totalPages} ({history.totalElements} total)
                </span>
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  disabled={history.last || loading}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next
                </button>
              </div>
            )}
          </>
        )}
      </div>
    </section>
  );
}
