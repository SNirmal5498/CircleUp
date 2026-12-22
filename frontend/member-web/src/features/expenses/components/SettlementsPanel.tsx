import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatMemberFallbackLabel } from '../api/expenseApi';
import type {
  ExpenseMemberOption,
  SettlementResponse,
  SettlementStatus,
} from '../types/expense';
import { formatApiAmountAsRupees } from '../utils/money';

interface SettlementsPanelProps {
  hasGroupSelected: boolean;
  isLoading: boolean;
  error: string | null;
  settlements: readonly SettlementResponse[];
  filterByCurrentUser: boolean;
  hasCurrentUser: boolean;
  members?: readonly ExpenseMemberOption[];
  onToggleFilter: (onlyMine: boolean) => void;
  onRecordSettlement: () => void;
}

function formatUserDisplay(
  userId: string,
  members?: readonly ExpenseMemberOption[],
): string {
  const member = members?.find(
    (item) => item.id.toLowerCase() === userId.toLowerCase(),
  );
  if (member?.label) {
    return member.label;
  }
  if (member?.email) {
    return member.email;
  }
  return formatMemberFallbackLabel(userId);
}

function settlementBadgeClass(status: SettlementStatus): string {
  return status === 'COMPLETED'
    ? 'cu-badge cu-badge--success'
    : 'cu-badge cu-badge--warning';
}

export function SettlementsPanel({
  hasGroupSelected,
  isLoading,
  error,
  settlements,
  filterByCurrentUser,
  hasCurrentUser,
  members,
  onToggleFilter,
  onRecordSettlement,
}: SettlementsPanelProps) {
  if (!hasGroupSelected) {
    return (
      <div className="cu-card cu-expenses-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No group selected</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          Select or load a group to record payments and review settlement history.
        </p>
      </div>
    );
  }

  return (
    <div className="cu-expenses-section-stack">
      <div className="cu-card">
        <div className="cu-expenses-header" style={{ alignItems: 'center' }}>
          <div>
            <h2 style={{ margin: 0, fontSize: '1.125rem' }}>Settlement History</h2>
            <p className="cu-muted" style={{ margin: '0.25rem 0 0' }}>
              Immutable log of partial and full debt settlements for this group.
            </p>
          </div>
          <div className="cu-expenses-actions">
            {hasCurrentUser && (
              <div role="group" aria-label="Settlement history filter" className="cu-expenses-actions">
                <button
                  type="button"
                  className={`cu-btn cu-btn--sm${!filterByCurrentUser ? ' cu-btn--primary' : ''}`}
                  onClick={() => onToggleFilter(false)}
                >
                  All Group
                </button>
                <button
                  type="button"
                  className={`cu-btn cu-btn--sm${filterByCurrentUser ? ' cu-btn--primary' : ''}`}
                  onClick={() => onToggleFilter(true)}
                >
                  My Settlements
                </button>
              </div>
            )}
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              onClick={onRecordSettlement}
            >
              Record Settlement
            </button>
          </div>
        </div>
      </div>

      {isLoading && (
        <div className="cu-card" role="status" aria-live="polite">
          <p className="cu-muted" style={{ margin: 0 }}>
            Loading settlement history...
          </p>
        </div>
      )}

      {error && (
        <StatusNotice
          title="Unable to Load Settlements"
          message={error}
          tone="danger"
        />
      )}

      {!isLoading && !error && settlements.length === 0 && (
        <div className="cu-card cu-expenses-empty">
          <h3 style={{ margin: 0, fontSize: '1rem' }}>No settlements recorded yet</h3>
          <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
            {filterByCurrentUser
              ? 'You have not participated in any recorded settlements for this group yet.'
              : 'Record a partial or full payment when members settle their balances.'}
          </p>
          <button
            type="button"
            className="cu-btn cu-btn--primary"
            onClick={onRecordSettlement}
          >
            Record Settlement
          </button>
        </div>
      )}

      {!isLoading && !error && settlements.length > 0 && (
        <div className="cu-card" style={{ padding: 0, overflow: 'hidden' }}>
          <div className="cu-expenses-table-wrap">
            <table className="cu-expenses-table">
              <thead>
                <tr>
                  <th>Paid By (Debtor)</th>
                  <th>Paid To (Creditor)</th>
                  <th>Amount</th>
                  <th>Status</th>
                  <th>Note</th>
                  <th>Settled At</th>
                </tr>
              </thead>
              <tbody>
                {settlements.map((settlement) => (
                  <tr key={settlement.id}>
                    <td className="cu-mono" title={settlement.fromUserId}>
                      {formatUserDisplay(settlement.fromUserId, members)}
                    </td>
                    <td className="cu-mono" title={settlement.toUserId}>
                      {formatUserDisplay(settlement.toUserId, members)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(settlement.amount)}
                    </td>
                    <td>
                      <span className={settlementBadgeClass(settlement.status)}>
                        {settlement.status}
                      </span>
                    </td>
                    <td>{settlement.note || '—'}</td>
                    <td>{settlement.settledAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}
