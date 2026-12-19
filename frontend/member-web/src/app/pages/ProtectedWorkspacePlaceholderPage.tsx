import { Link } from 'react-router-dom';
import { EmptyState } from '../../shared/components/EmptyState';
import {
  CalendarIcon,
  CheckCircleIcon,
  UsersIcon,
  WalletIcon,
} from '../../shared/components/Icons';
import { PageHeader } from '../../shared/components/PageHeader';
import { useAuth } from '../providers/authContext';

function getInitial(email?: string): string {
  const trimmed = email?.trim() ?? '';
  return trimmed.length > 0 ? trimmed.charAt(0).toUpperCase() : 'M';
}

export function ProtectedWorkspacePlaceholderPage() {
  const { user } = useAuth();

  return (
    <div className="cu-stack">
      <PageHeader
        title="Member Workspace"
        subtitle="Your personal hub for signed-in CircleUp activity and shared spaces."
        actions={
          <Link to="/dashboard" className="cu-btn cu-btn--sm">
            Back to Dashboard
          </Link>
        }
      />

      <section className="cu-card" aria-label="Account summary">
        <div className="cu-workspace-profile">
          <span className="cu-workspace-avatar" aria-hidden="true">
            {getInitial(user?.email)}
          </span>
          <div className="cu-workspace-meta">
            <p className="cu-workspace-email">{user?.email ?? 'Authenticated member'}</p>
            <p className="cu-workspace-sub">
              You are signed in and ready to explore CircleUp as features become available.
            </p>
          </div>
          <span className="cu-badge cu-badge--success">
            <CheckCircleIcon size={12} />
            <span>Active session</span>
          </span>
        </div>
      </section>

      <section className="cu-dashboard-grid" aria-label="Workspace modules">
        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Your Groups</h2>
            <span className="cu-badge">Coming soon</span>
          </div>
          <EmptyState
            icon={<UsersIcon size={20} />}
            title="No groups connected yet"
            description="Your private circles and group chats will appear here once Groups is enabled."
          />
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Shared Plans &amp; Expenses</h2>
            <span className="cu-badge">Coming soon</span>
          </div>
          <EmptyState
            icon={<WalletIcon size={20} />}
            title="No shared expenses yet"
            description="Track balances, split receipts, and stay organized with your friends."
          />
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Upcoming Schedule</h2>
            <span className="cu-badge">Coming soon</span>
          </div>
          <EmptyState
            icon={<CalendarIcon size={20} />}
            title="Your schedule is clear"
            description="Events and meetups you join across CircleUp will be summarized here."
          />
        </article>
      </section>
    </div>
  );
}
