import { ArrowRightIcon, UsersIcon } from '../../../shared/components/Icons';
import type { GroupSummary } from '../types';

interface GroupsListProps {
  groups: GroupSummary[];
  selectedGroupId: string | null;
  onSelect: (groupId: string) => void;
}

function formatDate(iso: string | null): string | null {
  if (!iso) {
    return null;
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return null;
  }
  return date.toLocaleDateString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
  });
}

function getGroupInitial(name: string): string {
  const trimmed = name.trim();
  return trimmed.length > 0 ? trimmed.charAt(0).toUpperCase() : 'G';
}

/**
 * Responsive grid of the member's groups. Each entry is a semantic button so
 * keyboard and screen-reader users can open details; selection state is
 * conveyed with aria-current for accessibility.
 */
export function GroupsList({ groups, selectedGroupId, onSelect }: GroupsListProps) {
  return (
    <ul className="cu-group-grid" aria-label="My groups">
      {groups.map((group) => {
        const isSelected = group.groupId === selectedGroupId;
        const createdLabel = formatDate(group.createdAt);

        return (
          <li key={group.groupId} className="cu-group-grid-item">
            <button
              type="button"
              className={
                isSelected
                  ? 'cu-card cu-group-card cu-group-card--selected'
                  : 'cu-card cu-group-card'
              }
              aria-current={isSelected ? 'true' : undefined}
              onClick={() => onSelect(group.groupId)}
            >
              <div className="cu-group-card-head">
                <span className="cu-group-avatar" aria-hidden="true">
                  {getGroupInitial(group.name)}
                </span>
                <div className="cu-group-card-title-wrap">
                  <div className="cu-inv-card-top">
                    <h3 className="cu-group-card-title">{group.name}</h3>
                    {group.status === 'ARCHIVED' ? (
                      <span className="cu-badge cu-badge--warning">ARCHIVED</span>
                    ) : null}
                  </div>
                  {createdLabel ? (
                    <span className="cu-group-meta-text">Created {createdLabel}</span>
                  ) : null}
                </div>
              </div>

              <p className="cu-group-card-desc">
                {group.description && group.description.length > 0
                  ? group.description
                  : 'No description yet.'}
              </p>

              <div className="cu-group-card-footer">
                <span className="cu-group-card-hint">
                  <UsersIcon size={14} /> View details
                </span>
                <span className="cu-group-card-arrow" aria-hidden="true">
                  <ArrowRightIcon size={15} />
                </span>
              </div>
            </button>
          </li>
        );
      })}
    </ul>
  );
}
