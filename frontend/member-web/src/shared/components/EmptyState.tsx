import type { ReactNode } from 'react';

interface EmptyStateProps {
  icon: ReactNode;
  title: string;
  description: string;
  action?: ReactNode;
}

export function EmptyState({ icon, title, description, action }: EmptyStateProps) {
  return (
    <div className="cu-empty-state">
      <div className="cu-empty-icon">{icon}</div>
      <h3 className="cu-empty-title">{title}</h3>
      <p className="cu-empty-desc">{description}</p>
      {action}
    </div>
  );
}
