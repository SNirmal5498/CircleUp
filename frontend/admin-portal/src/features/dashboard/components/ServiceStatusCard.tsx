import type { ReactNode } from 'react';

export type ServiceHealthState = 'operational' | 'degraded' | 'unavailable';

export interface PlatformServiceItem {
  id: string;
  name: string;
  role: string;
  state: ServiceHealthState;
  statusText: string;
  detail: string;
  icon: ReactNode;
}

interface ServiceStatusCardProps {
  services: PlatformServiceItem[];
}

export function ServiceStatusCard({ services }: ServiceStatusCardProps) {
  return (
    <ul className="cu-service-list" aria-label="Platform service statuses">
      {services.map((service) => {
        const badgeClass =
          service.state === 'operational'
            ? 'cu-badge cu-badge--success'
            : service.state === 'degraded'
              ? 'cu-badge cu-badge--warning'
              : 'cu-badge cu-badge--muted';

        const dotClass =
          service.state === 'operational'
            ? 'cu-status-dot cu-status-dot--ok'
            : service.state === 'degraded'
              ? 'cu-status-dot cu-status-dot--warn'
              : 'cu-status-dot cu-status-dot--unknown';

        return (
          <li key={service.id} className="cu-service-row">
            <div className="cu-service-main">
              <span className="cu-service-icon" aria-hidden="true">
                {service.icon}
              </span>
              <div className="cu-service-meta">
                <div className="cu-service-name">
                  <span>{service.name}</span>
                  <span className="cu-service-role">{service.role}</span>
                </div>
                <p className="cu-service-detail">{service.detail}</p>
              </div>
            </div>
            <span className={badgeClass}>
              <span className={dotClass} aria-hidden="true" />
              <span>{service.statusText}</span>
            </span>
          </li>
        );
      })}
    </ul>
  );
}
