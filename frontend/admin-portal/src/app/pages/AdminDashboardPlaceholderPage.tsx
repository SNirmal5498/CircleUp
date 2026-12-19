import {
  CalendarIcon,
  CheckCircleIcon,
  DatabaseIcon,
  FlagIcon,
  LayersIcon,
  ScaleIcon,
  ServerIcon,
  ShieldIcon,
  TerminalIcon,
  UsersIcon,
} from '../../shared/components/AdminIcons';
import { DashboardStatCard } from '../../features/dashboard/components/DashboardStatCard';
import { QuickActionCard } from '../../features/dashboard/components/QuickActionCard';
import {
  RecentActivityPanel,
  type AdminActivityRecord,
} from '../../features/dashboard/components/RecentActivityPanel';
import {
  ServiceStatusCard,
  type PlatformServiceItem,
} from '../../features/dashboard/components/ServiceStatusCard';
import { useAdminAuth } from '../providers/adminAuthContext';

const STAT_METRICS = [
  {
    id: 'members',
    label: 'Total Registered Members',
    value: 'Not Connected',
    statusLabel: 'Awaiting Service Integration',
    description: 'Requires an admin user-metrics endpoint from Auth / User Service.',
    icon: <UsersIcon size={18} />,
  },
  {
    id: 'groups',
    label: 'Active Groups',
    value: 'Not Connected',
    statusLabel: 'Awaiting Service Integration',
    description: 'Pending Group Service administration summary endpoint.',
    icon: <LayersIcon size={18} />,
  },
  {
    id: 'events',
    label: 'Upcoming Events',
    value: 'Not Connected',
    statusLabel: 'Awaiting Service Integration',
    description: 'Pending Event Service administration summary endpoint.',
    icon: <CalendarIcon size={18} />,
  },
  {
    id: 'reports',
    label: 'Pending Moderation Reports',
    value: 'Not Connected',
    statusLabel: 'Awaiting Service Integration',
    description: 'Pending Moderation Report Service endpoint (Agent 4).',
    icon: <FlagIcon size={18} />,
  },
];

const PLATFORM_SERVICES: PlatformServiceItem[] = [
  {
    id: 'auth-service',
    name: 'Auth Service',
    role: 'Identity & JWT',
    state: 'unavailable',
    statusText: 'Status unavailable',
    detail: 'Actuator health endpoint is not exposed through the public /api gateway proxy.',
    icon: <ShieldIcon size={17} />,
  },
  {
    id: 'member-web',
    name: 'Member Web',
    role: 'Frontend Portal',
    state: 'unavailable',
    statusText: 'Status unavailable',
    detail: 'No cross-portal uptime or telemetry probe is configured.',
    icon: <LayersIcon size={17} />,
  },
  {
    id: 'admin-portal',
    name: 'Admin Portal',
    role: 'Frontend Portal',
    state: 'unavailable',
    statusText: 'Status unavailable',
    detail: 'Live availability status is not reported solely from client rendering.',
    icon: <TerminalIcon size={17} />,
  },
  {
    id: 'postgresql',
    name: 'PostgreSQL',
    role: 'Primary Database',
    state: 'unavailable',
    statusText: 'Status unavailable',
    detail: 'Database health is monitored internally and never exposed directly to browsers.',
    icon: <DatabaseIcon size={17} />,
  },
  {
    id: 'redis',
    name: 'Redis',
    role: 'Rate Limit & Sessions',
    state: 'unavailable',
    statusText: 'Status unavailable',
    detail: 'Cache and session-store health are monitored internally and not exposed to browsers.',
    icon: <ServerIcon size={17} />,
  },
];

const EMPTY_ACTIVITY_RECORDS: AdminActivityRecord[] = [];

function formatCurrentDate(): string {
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'long',
    year: 'numeric',
    month: 'long',
    day: 'numeric',
  }).format(new Date());
}

export function AdminDashboardPlaceholderPage() {
  const { isAuthenticated, isAdmin, user } = useAdminAuth();
  const todayLabel = formatCurrentDate();

  return (
    <div className="cu-stack">
      <section className="cu-overview-hero" aria-labelledby="admin-overview-heading">
        <div className="cu-overview-copy">
          <div className="cu-overview-kicker">
            <span className="cu-badge cu-badge--primary">CircleUp Administration</span>
            <span className="cu-overview-date">{todayLabel}</span>
          </div>
          <h1 id="admin-overview-heading" className="cu-overview-title">
            Platform Overview
          </h1>
          <p className="cu-overview-subtitle">
            Monitor CircleUp&apos;s platform activity and administration status from one place.
          </p>
        </div>

        <div className="cu-session-box" aria-label="Current administrator session">
          <div className="cu-session-row">
            <span className="cu-session-label">Administrator</span>
            <span className="cu-session-value">{user?.email ?? 'Unavailable'}</span>
          </div>
          <div className="cu-session-row">
            <span className="cu-session-label">Session Status</span>
            {isAuthenticated && isAdmin ? (
              <span className="cu-badge cu-badge--success">
                <CheckCircleIcon size={12} />
                <span>Active ROLE_ADMIN</span>
              </span>
            ) : (
              <span className="cu-badge cu-badge--warning">Inactive</span>
            )}
          </div>
        </div>
      </section>

      <section aria-labelledby="platform-metrics-heading">
        <div className="cu-section-header">
          <h2 id="platform-metrics-heading" className="cu-section-title">
            Platform Metrics
          </h2>
          <span className="cu-section-meta">Backend metric integrations pending</span>
        </div>
        <div className="cu-stats-grid">
          {STAT_METRICS.map((metric) => (
            <DashboardStatCard
              key={metric.id}
              label={metric.label}
              value={metric.value}
              statusLabel={metric.statusLabel}
              description={metric.description}
              icon={metric.icon}
              availability="unavailable"
            />
          ))}
        </div>
      </section>

      <div className="cu-two-col">
        <section className="cu-card" aria-labelledby="platform-services-heading">
          <div className="cu-panel-header">
            <div>
              <h2 id="platform-services-heading" className="cu-panel-title">
                Platform Services
              </h2>
              <p className="cu-panel-subtitle">
                Infrastructure health is reported only from verified endpoints.
              </p>
            </div>
            <span className="cu-badge cu-badge--muted">Monitoring pending</span>
          </div>
          <ServiceStatusCard services={PLATFORM_SERVICES} />
        </section>

        <section className="cu-card" aria-labelledby="recent-activity-heading">
          <div className="cu-panel-header">
            <div>
              <h2 id="recent-activity-heading" className="cu-panel-title">
                Recent Admin Activity
              </h2>
              <p className="cu-panel-subtitle">
                Audit trail of administrative changes and reviews.
              </p>
            </div>
            <span className="cu-badge cu-badge--muted">0 records</span>
          </div>
          <RecentActivityPanel records={EMPTY_ACTIVITY_RECORDS} />
        </section>
      </div>

      <section aria-labelledby="quick-admin-links-heading">
        <div className="cu-section-header">
          <h2 id="quick-admin-links-heading" className="cu-section-title">
            Quick Administration Links
          </h2>
          <span className="cu-section-meta">Available administration workspaces</span>
        </div>
        <div className="cu-quick-grid">
          <QuickActionCard
            title="Admin Console"
            description="Open the protected ROLE_ADMIN operational console shell."
            icon={<TerminalIcon size={18} />}
            badgeText="Available"
            to="/console"
          />
          <QuickActionCard
            title="User Management"
            description="Review registered accounts, status flags, and role assignments."
            icon={<UsersIcon size={18} />}
            badgeText="Future Integration"
          />
          <QuickActionCard
            title="Platform Rules"
            description="Manage community guidelines and automated rule policies (Agent 3)."
            icon={<ScaleIcon size={18} />}
            badgeText="Agent 3"
          />
          <QuickActionCard
            title="Moderation Reports"
            description="Review flagged content and resolve member reports (Agent 4)."
            icon={<FlagIcon size={18} />}
            badgeText="Agent 4"
          />
        </div>
      </section>
    </div>
  );
}
