import type { GroupSummary } from '../types';

interface GroupsListProps {
  groups: GroupSummary[];
  selectedGroupId: string | null;
  onSelect: (groupId: string) => void;
}

/**
 * Read-only list of the member's groups. Each entry is a button so keyboard
 * and screen-reader users can open details; selection state is conveyed with
 * aria-current for accessibility.
 */
export function GroupsList({ groups, selectedGroupId, onSelect }: GroupsListProps) {
  return (
    <ul className="cu-stack" aria-label="My groups">
      {groups.map((group) => (
        <li key={group.groupId}>
          <button
            type="button"
            className={
              group.groupId === selectedGroupId
                ? 'cu-card cu-card--compact cu-card--interactive cu-card--selected'
                : 'cu-card cu-card--compact cu-card--interactive'
            }
            aria-current={group.groupId === selectedGroupId ? 'true' : undefined}
            onClick={() => onSelect(group.groupId)}
          >
            <div className="cu-panel-header">
              <h3 className="cu-panel-title">{group.name}</h3>
            </div>
            <p className="cu-muted">
              {group.description && group.description.length > 0
                ? group.description
                : 'No description yet.'}
            </p>
          </button>
        </li>
      ))}
    </ul>
  );
}
