import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRightIcon } from '../../../shared/components/AdminIcons';

interface QuickActionCardProps {
  title: string;
  description: string;
  icon: ReactNode;
  badgeText?: string;
  to?: string;
}

export function QuickActionCard({
  title,
  description,
  icon,
  badgeText,
  to,
}: QuickActionCardProps) {
  if (to) {
    return (
      <Link to={to} className="cu-quick-card cu-quick-card--active">
        <div className="cu-quick-top">
          <span className="cu-quick-icon" aria-hidden="true">
            {icon}
          </span>
          {badgeText && <span className="cu-badge cu-badge--primary">{badgeText}</span>}
        </div>
        <div className="cu-quick-body">
          <h3 className="cu-quick-title">{title}</h3>
          <p className="cu-quick-desc">{description}</p>
        </div>
        <span className="cu-quick-cta">
          <span>Open</span>
          <ArrowRightIcon size={15} />
        </span>
      </Link>
    );
  }

  return (
    <div className="cu-quick-card cu-quick-card--disabled" aria-disabled="true">
      <div className="cu-quick-top">
        <span className="cu-quick-icon cu-quick-icon--muted" aria-hidden="true">
          {icon}
        </span>
        <span className="cu-badge cu-badge--muted">{badgeText ?? 'Coming Soon'}</span>
      </div>
      <div className="cu-quick-body">
        <h3 className="cu-quick-title">{title}</h3>
        <p className="cu-quick-desc">{description}</p>
      </div>
      <span className="cu-quick-cta cu-quick-cta--muted">Coming Soon</span>
    </div>
  );
}
