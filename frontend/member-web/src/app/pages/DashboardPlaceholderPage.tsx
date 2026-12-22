import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { groupsApi } from '../../features/groups/api/groupsApi';
import type { GroupSummary } from '../../features/groups/types';
import { invitationsApi } from '../../features/invitations/api/invitationsApi';
import type { Invitation } from '../../features/invitations/types';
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
    description: 'Create or open groups to plan together with friends.',
    icon: UsersIcon,
    to: '/groups',
    badge: 'Live',
  },
  {
    title: 'View Invitations',
    description: 'Keep track of group invites and respond in one tap.',
    icon: MailIcon,
    to: '/invitations',
    badge: 'Live',
  },
  {
    title: 'Manage Expenses',
    description: 'Split bills fairly and keep everyone on the same page.',
    icon: WalletIcon,
    to: '/expenses',
    badge: 'Live',
  },
  {
    title: 'Media Albums',
    description: 'Upload and browse shared group photos and albums.',
    icon: ImageIcon,
    to: '/media',
    badge: 'Live',
  },
];

export function DashboardPlaceholderPage() {
  const { isAuthenticated, user } = useAuth();
  const greeting = getGreeting();
  const [groups, setGroups] = useState<GroupSummary[]>([]);
  const [invitations, setInvitations] = useState<Invitation[]>([]);
  const [loadedForUser, setLoadedForUser] = useState<string | null>(null);

  const activeUserId = isAuthenticated && user?.id ? user.id : null;
  const loading = Boolean(activeUserId) && loadedForUser !== activeUserId;

  useEffect(() => {
    if (!activeUserId) {
      return;
    }

    let cancelled = false;
    Promise.allSettled([
      groupsApi.listGroupsForMember(activeUserId),
      invitationsApi.listInvitationsForUser(activeUserId),
    ])
      .then(([groupsResult, invitationsResult]) => {
        if (cancelled) return;
        setGroups(
          groupsResult.status === 'fulfilled' && Array.isArray(groupsResult.value)
            ? groupsResult.value
            : [],
        );
        setInvitations(
          invitationsResult.status === 'fulfilled' && Array.isArray(invitationsResult.value)
            ? invitationsResult.value
            : [],
        );
      })
      .finally(() => {
        if (!cancelled) setLoadedForUser(activeUserId);
      });

    return () => {
      cancelled = true;
    };
  }, [activeUserId]);

  const visibleGroups = activeUserId ? groups : [];
  const visibleInvitations = activeUserId ? invitations : [];
  const pendingInvitations = visibleInvitations.filter((inv) => inv.status === 'PENDING');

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
              <Link to="/groups" className="cu-btn cu-btn--primary">
                <span>Open My Groups</span>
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
          <span className="cu-muted">Connected to live CircleUp services</span>
        </div>

        <div className="cu-actions-grid">
          {QUICK_ACTIONS.map((action) => {
            const Icon = action.icon;
            return (
              <Link key={action.title} to={action.to} className="cu-action-card" style={{ textDecoration: 'none', color: 'inherit' }}>
                <div className="cu-action-top">
                  <span className="cu-action-icon">
                    <Icon size={18} />
                  </span>
                  <span className="cu-badge cu-badge--primary">{action.badge}</span>
                </div>
                <div>
                  <h3 className="cu-action-title">{action.title}</h3>
                  <p className="cu-action-desc">{action.description}</p>
                </div>
              </Link>
            );
          })}
        </div>
      </section>

      <section className="cu-dashboard-grid" aria-label="Activity overview">
        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">My Groups</h2>
            <span className="cu-badge">{loading ? 'Loading...' : `${visibleGroups.length} ${visibleGroups.length === 1 ? 'group' : 'groups'}`}</span>
          </div>
          {visibleGroups.length > 0 ? (
            <div className="cu-stack">
              {visibleGroups.slice(0, 3).map((group) => (
                <div key={group.groupId} className="cu-panel-header">
                  <span>{group.name}</span>
                  <Link to={`/groups/${group.groupId}/expenses`} className="cu-btn">
                    Expenses
                  </Link>
                </div>
              ))}
              <Link to="/groups" className="cu-btn">
                View all groups
              </Link>
            </div>
          ) : (
            <EmptyState
              icon={<UsersIcon size={20} />}
              title="No groups yet"
              description="Create your first group in Groups to start sharing expenses and media."
            />
          )}
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Upcoming Events</h2>
            <span className="cu-badge">Coming soon</span>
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
            <span className="cu-badge">{loading ? 'Loading...' : `${pendingInvitations.length} pending`}</span>
          </div>
          {pendingInvitations.length > 0 ? (
            <div className="cu-stack">
              <p className="cu-muted">
                You have {pendingInvitations.length} pending group {pendingInvitations.length === 1 ? 'invitation' : 'invitations'}.
              </p>
              <Link to="/invitations" className="cu-btn cu-btn--primary">
                Review invitations
              </Link>
            </div>
          ) : (
            <EmptyState
              icon={<MailIcon size={20} />}
              title="You're all caught up"
              description="New group invitations from friends will show up here for quick responses."
            />
          )}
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
