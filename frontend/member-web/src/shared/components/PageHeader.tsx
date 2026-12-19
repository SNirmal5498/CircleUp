import type { ReactNode } from 'react';

interface PageHeaderProps {
  title: string;
  subtitle?: string;
  actions?: ReactNode;
}

export function PageHeader({ title, subtitle, actions }: PageHeaderProps) {
  return (
    <header className="cu-page-header">
      <div>
        <h1 className="cu-page-title">{title}</h1>
        {subtitle && <p className="cu-page-subtitle">{subtitle}</p>}
      </div>
      {actions && <div className="cu-topbar-actions">{actions}</div>}
    </header>
  );
}
