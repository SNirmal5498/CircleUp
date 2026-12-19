import { Link } from 'react-router-dom';
import { EmptyState } from '../../shared/components/EmptyState';
import {
  ActivityIcon,
  ArrowRightIcon,
  CalendarIcon,
  ImageIcon,
  MailIcon,
  SparklesIcon,
  UsersIcon,
  WalletIcon,
} from '../../shared/components/Icons';
import { useAuth } from '../providers/authContext';

function getGreeting(): string {
  const hour = new Date().getHours();
  if (hour < 12) return 'Good morning';
  if (hour < 18) return 'Good afternoon';
  return 'Good evening';
}

const QUICK_ACTIONS = [
  {
    title: 'Create a Group',
    description: 'Bring close friends or roommates together in one shared circle.',
    icon: UsersIcon,
  },
  {
    title: 'Plan an Event',
    description: 'Schedule dinners, trips, and hangouts with easy RSVPs.',
    icon: CalendarIcon,
  },
  {
    title: 'View Invitations',
    description: 'Keep track of group invites and respond in one tap.',
    icon: MailIcon,
  },
  {
    title: 'Manage Expenses',
    description: 'Split bills fairly and keep everyone on the same page.',
    icon: WalletIcon,
  },
];

export function DashboardPlaceholderPage() {
  const { isAuthenticated, user } = useAuth();
  const greeting = getGreeting();

  return (
    <div className="cu-stack">
      <section className="cu-welcome-banner" aria-labelledby="dashboard-welcome-heading">
        <div className="cu-welcome-content">
          <span className="cu-badge cu-badge--primary">
            <SparklesIcon size={12} />
            <span>CircleUp Member</span>
          </span>
          <h1 id="dashboard-welcome-heading" className="cu-welcome-title">
            {isAuthenticated && user
              ? `${greeting}, welcome back`
              : `${greeting}, welcome to CircleUp`}
          </h1>
          <p className="cu-welcome-subtitle">
            Your people. Your plans. Your moments. Keep every group, outing, and shared expense
            organized in one calm place.
          </p>

          <div className="cu-welcome-actions">
            {isAuthenticated ? (
              <Link to="/workspace" className="cu-btn cu-btn--primary">
                <span>Open Member Workspace</span>
                <ArrowRightIcon size={16} />
              </Link>
            ) : (
              <>
                <Link to="/login" className="cu-btn cu-btn--primary">
                  Sign In
                </Link>
                <Link to="/register" className="cu-btn">
                  Create Account
                </Link>
              </>
            )}
          </div>
        </div>

        <div className="cu-welcome-visual" aria-hidden="true">
          <div className="cu-circle-orbit">
            <div className="cu-orbit-node cu-orbit-node--center">
              <UsersIcon size={22} />
            </div>
            <div className="cu-orbit-node cu-orbit-node--top">
              <CalendarIcon size={16} />
            </div>
            <div className="cu-orbit-node cu-orbit-node--right">
              <WalletIcon size={16} />
            </div>
            <div className="cu-orbit-node cu-orbit-node--bottom">
              <ImageIcon size={16} />
            </div>
          </div>
        </div>
      </section>

      <section aria-labelledby="quick-actions-heading">
        <div className="cu-section-header">
          <h2 id="quick-actions-heading" className="cu-section-title">
            Quick Actions
          </h2>
          <span className="cu-muted">Available as features roll out</span>
        </div>

        <div className="cu-actions-grid">
          {QUICK_ACTIONS.map((action) => {
            const Icon = action.icon;
            return (
              <div key={action.title} className="cu-action-card">
                <div className="cu-action-top">
                  <span className="cu-action-icon">
                    <Icon size={18} />
                  </span>
                  <span className="cu-badge">Coming soon</span>
                </div>
                <div>
                  <h3 className="cu-action-title">{action.title}</h3>
                  <p className="cu-action-desc">{action.description}</p>
                </div>
              </div>
            );
          })}
        </div>
      </section>

      <section className="cu-dashboard-grid" aria-label="Activity overview">
        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">My Groups</h2>
            <span className="cu-badge">0 groups</span>
          </div>
          <EmptyState
            icon={<UsersIcon size={20} />}
            title="No groups yet"
            description="Create your first group and start planning together once Groups goes live."
          />
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Upcoming Events</h2>
            <span className="cu-badge">0 events</span>
          </div>
          <EmptyState
            icon={<CalendarIcon size={20} />}
            title="Nothing on the calendar"
            description="Coordinate dinners, weekend trips, and hangouts right here when Events arrives."
          />
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Pending Invitations</h2>
            <span className="cu-badge">0 pending</span>
          </div>
          <EmptyState
            icon={<MailIcon size={20} />}
            title="You're all caught up"
            description="New group invitations from friends will show up here for quick responses."
          />
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Recent Activity</h2>
            <span className="cu-badge">Quiet for now</span>
          </div>
          <EmptyState
            icon={<ActivityIcon size={20} />}
            title="No recent activity"
            description="Updates from your groups, shared expenses, and plans will appear here."
          />
        </article>
      </section>
    </div>
  );
}
