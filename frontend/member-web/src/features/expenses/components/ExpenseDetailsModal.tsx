import { StatusNotice } from '../../../shared/components/StatusNotice';
import type { ExpenseMemberOption, ExpenseResponse } from '../types/expense';
import {
  formatApiAmountAsRupees,
  formatBasisPointsAsPercent,
  parsePercentageToBasisPoints,
} from '../utils/money';

interface ExpenseDetailsModalProps {
  isOpen: boolean;
  isLoading: boolean;
  error: string | null;
  expense: ExpenseResponse | null;
  members?: readonly ExpenseMemberOption[];
  onClose: () => void;
  onEdit: (expenseId: string) => void;
}

function formatUserLabel(
  userId: string,
  members?: readonly ExpenseMemberOption[],
): string {
  const match = members?.find(
    (member) => member.id.toLowerCase() === userId.toLowerCase(),
  );
  if (match?.label) {
    return `${match.label} (${userId})`;
  }
  if (match?.email) {
    return `${match.email} (${userId})`;
  }
  return userId;
}

function formatPercentageDisplay(value: number | string | null): string {
  if (value === null || value === undefined) {
    return '—';
  }
  const bps = parsePercentageToBasisPoints(value);
  if (bps === null) {
    return `${String(value)}%`;
  }
  return formatBasisPointsAsPercent(bps);
}

export function ExpenseDetailsModal({
  isOpen,
  isLoading,
  error,
  expense,
  members,
  onClose,
  onEdit,
}: ExpenseDetailsModalProps) {
  if (!isOpen) {
    return null;
  }

  return (
    <div
      className="cu-expenses-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="expense-details-title"
    >
      <div className="cu-expenses-modal">
        <div className="cu-expenses-modal-header">
          <h2 id="expense-details-title">Expense Details</h2>
          <button type="button" className="cu-btn cu-btn--sm" onClick={onClose}>
            Close
          </button>
        </div>

        {isLoading && (
          <p className="cu-muted" role="status">
            Loading expense details...
          </p>
        )}

        {error && (
          <StatusNotice title="Unable to Load Expense" message={error} tone="danger" />
        )}

        {!isLoading && !error && expense && (
          <>
            <dl className="cu-expenses-meta-grid">
              <div className="cu-expenses-meta-item">
                <dt>Description</dt>
                <dd>
                  <strong>{expense.description}</strong>
                </dd>
              </div>
              <div className="cu-expenses-meta-item">
                <dt>Total Amount</dt>
                <dd className="cu-expenses-amount-cell">
                  {formatApiAmountAsRupees(expense.totalAmount)}
                </dd>
              </div>
              <div className="cu-expenses-meta-item">
                <dt>Split Type</dt>
                <dd>
                  <span className="cu-badge cu-badge--primary">{expense.splitType}</span>
                </dd>
              </div>
              <div className="cu-expenses-meta-item">
                <dt>Expense Date</dt>
                <dd>{expense.expenseDate}</dd>
              </div>
              <div className="cu-expenses-meta-item">
                <dt>Paid By</dt>
                <dd className="cu-mono">{formatUserLabel(expense.paidByUserId, members)}</dd>
              </div>
              <div className="cu-expenses-meta-item">
                <dt>Group ID</dt>
                <dd className="cu-mono">{expense.groupId}</dd>
              </div>
            </dl>

            <h3 style={{ margin: '0 0 0.75rem', fontSize: '1rem' }}>
              Participant Splits ({expense.splits.length})
            </h3>
            <div className="cu-expenses-table-wrap">
              <table className="cu-expenses-table">
                <thead>
                  <tr>
                    <th>Participant</th>
                    <th>Share Amount</th>
                    <th>Paid Amount</th>
                    <th>Share Percentage</th>
                  </tr>
                </thead>
                <tbody>
                  {expense.splits.map((split) => (
                    <tr key={split.id}>
                      <td className="cu-mono">
                        {formatUserLabel(split.userId, members)}
                      </td>
                      <td className="cu-expenses-amount-cell">
                        {formatApiAmountAsRupees(split.shareAmount)}
                      </td>
                      <td className="cu-expenses-amount-cell">
                        {formatApiAmountAsRupees(split.paidAmount)}
                      </td>
                      <td>{formatPercentageDisplay(split.sharePercentage)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="cu-expenses-modal-footer">
              <button type="button" className="cu-btn" onClick={onClose}>
                Close
              </button>
              <button
                type="button"
                className="cu-btn cu-btn--primary"
                onClick={() => onEdit(expense.id)}
              >
                Edit Expense
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
