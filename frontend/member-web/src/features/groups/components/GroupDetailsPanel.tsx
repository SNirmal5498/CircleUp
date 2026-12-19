import { CheckCircleIcon, UserIcon } from '../../../shared/components/Icons';
import type { GroupDetails } from '../types';

interface GroupDetailsPanelProps {
  details: GroupDetails;
  onBack: () => void;
}

function roleBadgeClass(role: string): string {
  return role === 'OWNER' ? 'cu-badge cu-badge--primary' : 'cu-badge cu-badge--success';
}

/**
 * Detail panel for one group: its own information plus the member list that
 * Group Service returns inside GroupDetails.members.
 */
export function GroupDetailsPanel({ details, onBack }: GroupDetailsPanelProps) {
  return (
    <section className="cu-card" aria-label={`Details for group ${details.name}`}>
      <div className="cu-panel-header">
        <h2 className="cu-panel-title">{details.name}</h2>
        <button type="button" className="cu-btn cu-btn--sm" onClick={onBack}>
          Back to my groups
        </button>
      </div>

      <p className="cu-muted">
        {details.description && details.description.length > 0
          ? details.description
          : 'No description yet.'}
      </p>

      <div className="cu-section-header">
        <h3 className="cu-section-title">Members</h3>
        <span className="cu-badge">{details.members.length} members</span>
      </div>

      <ul className="cu-stack" aria-label="Group members">
        {details.members.map((member) => (
          <li key={`${details.groupId}-${member.userId}`} className="cu-panel-header">
            <span className="cu-action-title">
              <UserIcon size={14} /> {member.userId}
            </span>
            <span className={roleBadgeClass(member.role)}>
              {member.role === 'OWNER' ? <CheckCircleIcon size={12} /> : null} {member.role}
            </span>
          </li>
        ))}
      </ul>
    </section>
  );
}
