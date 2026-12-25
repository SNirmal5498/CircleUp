import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { notificationsApi } from '../api/notificationsApi';
import type { UpdateNotificationPreferencesRequest } from '../types/notificationTypes';

const PREFERENCE_ITEMS: Array<{
  key: keyof UpdateNotificationPreferencesRequest;
  label: string;
  description: string;
}> = [
  {
    key: 'inAppEnabled',
    label: 'In-app notifications',
    description: 'Master toggle for all CircleUp in-app notifications.',
  },
  {
    key: 'groupEventsEnabled',
    label: 'Group notifications',
    description: 'Invitations, membership updates, and role changes.',
  },
  {
    key: 'expenseEventsEnabled',
    label: 'Expense notifications',
    description: 'New expenses, updates, and recorded settlements.',
  },
  {
    key: 'callEventsEnabled',
    label: 'Call notifications',
    description: 'Started and missed group audio/video calls.',
  },
  {
    key: 'reportEventsEnabled',
    label: 'Report notifications',
    description: 'Report submission confirmations and moderation decisions.',
  },
];

export function NotificationPreferencesCard() {
  const [form, setForm] = useState<UpdateNotificationPreferencesRequest | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [saveSuccess, setSaveSuccess] = useState<string | null>(null);

  const loadPreferences = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await notificationsApi.getPreferences();
      setForm({
        inAppEnabled: data.inAppEnabled,
        groupEventsEnabled: data.groupEventsEnabled,
        expenseEventsEnabled: data.expenseEventsEnabled,
        callEventsEnabled: data.callEventsEnabled,
        reportEventsEnabled: data.reportEventsEnabled,
      });
    } catch (error) {
      const status = normalizeApiError(error).status;
      setLoadError(
        status === 401
          ? 'Your session has expired. Please sign in again.'
          : 'Unable to load notification preferences right now.',
      );
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let active = true;
    notificationsApi
      .getPreferences()
      .then((data) => {
        if (active) {
          setForm({
            inAppEnabled: data.inAppEnabled,
            groupEventsEnabled: data.groupEventsEnabled,
            expenseEventsEnabled: data.expenseEventsEnabled,
            callEventsEnabled: data.callEventsEnabled,
            reportEventsEnabled: data.reportEventsEnabled,
          });
          setLoadError(null);
        }
      })
      .catch((error) => {
        if (active) {
          const status = normalizeApiError(error).status;
          setLoadError(
            status === 401
              ? 'Your session has expired. Please sign in again.'
              : 'Unable to load notification preferences right now.',
          );
        }
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, []);

  async function handleSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!form || saving) return;

    setSaving(true);
    setSaveError(null);
    setSaveSuccess(null);
    try {
      const updated = await notificationsApi.updatePreferences(form);
      setForm({
        inAppEnabled: updated.inAppEnabled,
        groupEventsEnabled: updated.groupEventsEnabled,
        expenseEventsEnabled: updated.expenseEventsEnabled,
        callEventsEnabled: updated.callEventsEnabled,
        reportEventsEnabled: updated.reportEventsEnabled,
      });
      setSaveSuccess('Notification preferences saved.');
    } catch (error) {
      const status = normalizeApiError(error).status;
      setSaveError(
        status === 401
          ? 'Your session has expired. Please sign in again.'
          : 'Could not save notification preferences. Please try again.',
      );
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="cu-card" style={{ padding: '24px' }} aria-labelledby="notif-prefs-heading">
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
        <h2 id="notif-prefs-heading" className="cu-section-title" style={{ margin: 0 }}>
          Notification Preferences
        </h2>
        {!loading && loadError ? (
          <button
            type="button"
            className="cu-btn cu-btn--ghost cu-btn--sm"
            onClick={() => void loadPreferences()}
          >
            Retry
          </button>
        ) : null}
      </div>

      {loading ? (
        <StatusNotice title="Loading preferences" message="Fetching your notification settings..." />
      ) : null}

      {!loading && loadError ? (
        <StatusNotice tone="danger" title="Preferences unavailable" message={loadError} />
      ) : null}

      {!loading && !loadError && form ? (
        <form onSubmit={(e) => void handleSave(e)} className="cu-stack" noValidate>
          {saveError ? (
            <StatusNotice tone="danger" title="Save failed" message={saveError} />
          ) : null}
          {saveSuccess ? (
            <StatusNotice tone="neutral" title="Saved" message={saveSuccess} />
          ) : null}

          <div className="cu-stack">
            {PREFERENCE_ITEMS.map((item) => {
              const checked = form[item.key];
              const disabled = saving || (item.key !== 'inAppEnabled' && !form.inAppEnabled);
              const labelId = `pref-label-${item.key}`;
              const descId = `pref-desc-${item.key}`;
              return (
                <div
                  key={item.key}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'space-between',
                    gap: '16px',
                    padding: '12px 14px',
                    border: '1px solid var(--cu-color-border)',
                    borderRadius: '10px',
                    opacity: disabled ? 0.55 : 1,
                    transition: 'opacity 160ms ease',
                  }}
                >
                  <div>
                    <div id={labelId} style={{ fontWeight: 600 }}>
                      {item.label}
                    </div>
                    <div
                      id={descId}
                      className="cu-muted"
                      style={{ fontSize: '0.85rem', marginTop: '2px' }}
                    >
                      {item.description}
                    </div>
                  </div>

                  <button
                    id={`pref-${item.key}`}
                    type="button"
                    role="switch"
                    aria-checked={checked}
                    aria-labelledby={labelId}
                    aria-describedby={descId}
                    disabled={disabled}
                    onClick={() => {
                      setSaveSuccess(null);
                      setForm((prev) => (prev ? { ...prev, [item.key]: !prev[item.key] } : prev));
                    }}
                    style={{
                      position: 'relative',
                      width: '44px',
                      height: '24px',
                      padding: 0,
                      borderRadius: '999px',
                      border: checked
                        ? '1px solid var(--cu-amber, #F59E0B)'
                        : '1px solid #475569',
                      backgroundColor: checked ? 'var(--cu-amber, #F59E0B)' : '#334155',
                      cursor: disabled ? 'not-allowed' : 'pointer',
                      flexShrink: 0,
                      transition: 'background-color 180ms ease, border-color 180ms ease',
                    }}
                  >
                    <span
                      aria-hidden="true"
                      style={{
                        position: 'absolute',
                        top: '2px',
                        left: checked ? '22px' : '2px',
                        width: '18px',
                        height: '18px',
                        borderRadius: '50%',
                        backgroundColor: checked ? '#0f172a' : '#94a3b8',
                        boxShadow: '0 1px 2px rgba(0, 0, 0, 0.3)',
                        transition: 'left 180ms ease, background-color 180ms ease',
                      }}
                    />
                  </button>
                </div>
              );
            })}
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button type="submit" className="cu-btn cu-btn--primary" disabled={saving}>
              {saving ? 'Saving...' : 'Save Preferences'}
            </button>
          </div>
        </form>
      ) : null}
    </section>
  );
}
