import { useCallback, useEffect, useState } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { notificationsApi } from '../api/notificationsApi';
import { NotificationPreferencesCard } from '../components/NotificationPreferencesCard';
import {
  NOTIFICATION_TYPE_LABELS,
  type NotificationResponse,
  type PageResponse,
} from '../types/notificationTypes';

const PAGE_SIZE = 20;

function formatDate(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString();
}

export function NotificationsPage() {
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<PageResponse<NotificationResponse> | null>(null);
  const [unreadCount, setUnreadCount] = useState<number>(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [markingAll, setMarkingAll] = useState(false);
  const [toastMessage, setToastMessage] = useState<string | null>(null);

  useEffect(() => {
    if (!toastMessage) return;
    const timer = window.setTimeout(() => setToastMessage(null), 3000);
    return () => window.clearTimeout(timer);
  }, [toastMessage]);

  const refreshData = useCallback(async (targetUnreadOnly: boolean, targetPage: number) => {
    setLoading(true);
    setLoadError(null);
    try {
      const [pageRes, countRes] = await Promise.all([
        notificationsApi.listNotifications({
          unreadOnly: targetUnreadOnly,
          page: targetPage,
          size: PAGE_SIZE,
        }),
        notificationsApi.getUnreadCount(),
      ]);
      setData(pageRes);
      setUnreadCount(countRes.unreadCount);
    } catch (error) {
      const status = normalizeApiError(error).status;
      setLoadError(
        status === 401
          ? 'Your session has expired. Please sign in again.'
          : 'Unable to load notifications right now.',
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    Promise.all([
      notificationsApi.listNotifications({ unreadOnly, page, size: PAGE_SIZE }),
      notificationsApi.getUnreadCount(),
    ])
      .then(([pageRes, countRes]) => {
        if (active) {
          setData(pageRes);
          setUnreadCount(countRes.unreadCount);
          setLoadError(null);
        }
      })
      .catch((error) => {
        if (active) {
          const status = normalizeApiError(error).status;
          setLoadError(
            status === 401
              ? 'Your session has expired. Please sign in again.'
              : 'Unable to load notifications right now.',
          );
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [unreadOnly, page]);

  async function handleMarkRead(id: string) {
    if (busyId || markingAll) return;
    setBusyId(id);
    setActionError(null);
    try {
      await notificationsApi.markAsRead(id);
      setToastMessage('Notification marked as read');
      await refreshData(unreadOnly, page);
    } catch {
      setActionError('Could not mark notification as read. Please try again.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleMarkAllRead() {
    if (markingAll || busyId || unreadCount === 0) return;
    setMarkingAll(true);
    setActionError(null);
    try {
      await notificationsApi.markAllAsRead();
      setToastMessage('All notifications marked as read');
      await refreshData(unreadOnly, 0);
      setPage(0);
    } catch {
      setActionError('Could not mark all notifications as read. Please try again.');
    } finally {
      setMarkingAll(false);
    }
  }

  return (
    <section className="cu-stack" aria-labelledby="notifications-heading">
      <header className="cu-page-header">
        <div>
          <h1 id="notifications-heading" className="cu-page-title">
            Notifications
          </h1>
          <p className="cu-page-subtitle">
            View updates from your groups, expenses, calls, and reports.
          </p>
        </div>
        <span className="cu-badge" aria-label="Unread notification count">
          {unreadCount} unread
        </span>
      </header>

      {toastMessage ? (
        <div className="cu-toast" role="status" aria-live="polite">
          {toastMessage}
        </div>
      ) : null}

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
          <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }} role="tablist" aria-label="Filter notifications">
            <button
              type="button"
              role="tab"
              aria-selected={!unreadOnly}
              className={!unreadOnly ? 'cu-btn cu-btn--primary cu-btn--sm' : 'cu-btn cu-btn--ghost cu-btn--sm'}
              onClick={() => {
                setUnreadOnly(false);
                setPage(0);
              }}
            >
              All
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={unreadOnly}
              className={unreadOnly ? 'cu-btn cu-btn--primary cu-btn--sm' : 'cu-btn cu-btn--ghost cu-btn--sm'}
              onClick={() => {
                setUnreadOnly(true);
                setPage(0);
              }}
            >
              Unread
            </button>
          </div>

          <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              onClick={() => void handleMarkAllRead()}
              disabled={loading || markingAll || unreadCount === 0}
            >
              {markingAll ? 'Updating...' : 'Mark all as read'}
            </button>
            <button
              type="button"
              className="cu-btn cu-btn--ghost cu-btn--sm"
              onClick={() => void refreshData(unreadOnly, page)}
              disabled={loading}
            >
              Refresh
            </button>
          </div>
        </div>

        {actionError ? (
          <div style={{ marginBottom: '16px' }}>
            <StatusNotice tone="danger" title="Action failed" message={actionError} />
          </div>
        ) : null}

        {loading ? (
          <StatusNotice title="Loading notifications" message="Fetching your latest notifications..." />
        ) : null}

        {!loading && loadError ? (
          <div className="cu-stack">
            <StatusNotice tone="danger" title="Could not load notifications" message={loadError} />
            <div>
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                onClick={() => void refreshData(unreadOnly, page)}
              >
                Retry
              </button>
            </div>
          </div>
        ) : null}

        {!loading && !loadError && data && data.content.length === 0 ? (
          <StatusNotice
            title={unreadOnly ? 'No unread notifications' : 'No notifications yet'}
            message={
              unreadOnly
                ? 'You are all caught up. Switch to All to review past notifications.'
                : 'Updates from your groups, expenses, calls, and reports will appear here.'
            }
          />
        ) : null}

        {!loading && !loadError && data && data.content.length > 0 ? (
          <>
            <div className="cu-stack">
              {data.content.map((item) => (
                <article
                  key={item.id}
                  style={{
                    border: '1px solid var(--cu-color-border)',
                    borderLeft: item.read
                      ? '3px solid var(--cu-color-border)'
                      : '3px solid var(--cu-amber, #F59E0B)',
                    borderRadius: '10px',
                    padding: '14px 16px',
                    opacity: item.read ? 0.8 : 1,
                  }}
                >
                  <div
                    style={{
                      display: 'flex',
                      justifyContent: 'space-between',
                      alignItems: 'flex-start',
                      gap: '12px',
                      flexWrap: 'wrap',
                    }}
                  >
                    <div style={{ flex: 1, minWidth: '200px' }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                        <strong>{item.title}</strong>
                        <span className="cu-badge">
                          {NOTIFICATION_TYPE_LABELS[item.type] ?? item.type}
                        </span>
                        {!item.read ? (
                          <span className="cu-badge cu-badge--warning">Unread</span>
                        ) : null}
                      </div>
                      <p style={{ margin: '6px 0 0', fontSize: '0.92rem' }}>{item.body}</p>
                      <p className="cu-muted" style={{ margin: '6px 0 0', fontSize: '0.82rem' }}>
                        {formatDate(item.createdAt)}
                      </p>
                    </div>

                    {!item.read ? (
                      <button
                        type="button"
                        className="cu-btn cu-btn--ghost cu-btn--sm"
                        disabled={busyId === item.id || markingAll}
                        onClick={() => void handleMarkRead(item.id)}
                      >
                        {busyId === item.id ? 'Marking...' : 'Mark as read'}
                      </button>
                    ) : null}
                  </div>
                </article>
              ))}
            </div>

            {data.totalPages > 1 ? (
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
                  disabled={data.first || loading}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  Previous
                </button>
                <span className="cu-muted" style={{ fontSize: '0.85rem' }}>
                  Page {data.page + 1} of {data.totalPages} ({data.totalElements} total)
                </span>
                <button
                  type="button"
                  className="cu-btn cu-btn--ghost cu-btn--sm"
                  disabled={data.last || loading}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next
                </button>
              </div>
            ) : null}
          </>
        ) : null}
      </div>

      <NotificationPreferencesCard />
    </section>
  );
}
