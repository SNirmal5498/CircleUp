import type { ReactNode } from 'react';

export type StatAvailability = 'connected' | 'unavailable';

interface DashboardStatCardProps {
  label: string;
  value: string;
  statusLabel: string;
  description: string;
  icon: ReactNode;
  availability?: StatAvailability;
}

export function DashboardStatCard({
  label,
  value,
  statusLabel,
  description,
  icon,
  availability = 'unavailable',
}: DashboardStatCardProps) {
  return (
    <article className="cu-stat-card">
      <div className="cu-stat-top">
        <span className="cu-stat-label">{label}</span>
        <span className="cu-stat-icon" aria-hidden="true">
          {icon}
        </span>
      </div>
      <div
        className={
          availability === 'unavailable'
            ? 'cu-stat-value cu-stat-value--unavailable'
            : 'cu-stat-value'
        }
      >
        {value}
      </div>
      <div className="cu-stat-footer">
        <span
          className={
            availability === 'connected'
              ? 'cu-badge cu-badge--success'
              : 'cu-badge cu-badge--muted'
          }
        >
          {statusLabel}
        </span>
        <p className="cu-stat-desc">{description}</p>
      </div>
    </article>
  );
}
