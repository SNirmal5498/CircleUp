import { formatMemberFallbackLabel } from '../api/expenseApi';
import type { ExpenseMemberOption, ExpenseResponse, SplitType } from '../types/expense';
import { formatApiAmountAsRupees } from '../utils/money';

interface ExpenseListProps {
  expenses: readonly ExpenseResponse[];
  isLoading: boolean;
  hasGroupSelected: boolean;
  members?: readonly ExpenseMemberOption[];
  onView: (expenseId: string) => void;
  onEdit: (expenseId: string) => void;
  onDelete: (expense: ExpenseResponse) => void;
  onAddExpense: () => void;
}

const SPLIT_TYPE_LABELS: Record<SplitType, string> = {
  EQUAL: 'Equal',
  FIXED: 'Fixed',
  PERCENTAGE: 'Percentage',
  CUSTOM: 'Custom',
};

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

export function ExpenseList({
  expenses,
  isLoading,
  hasGroupSelected,
  members,
  onView,
  onEdit,
  onDelete,
  onAddExpense,
}: ExpenseListProps) {
  if (isLoading) {
    return (
      <div className="cu-card" role="status" aria-live="polite">
        <p className="cu-muted" style={{ margin: 0 }}>
          Loading group expenses...
        </p>
      </div>
    );
  }

  if (!hasGroupSelected) {
    return (
      <div className="cu-card cu-expenses-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No group selected</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          Select a group from the dropdown above to view and manage expenses.
        </p>
      </div>
    );
  }

  if (expenses.length === 0) {
    return (
      <div className="cu-card cu-expenses-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No expenses recorded yet</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          This group does not have any expenses yet. Add the first expense to start tracking shared costs.
        </p>
        <button
          type="button"
          className="cu-btn cu-btn--primary"
          onClick={onAddExpense}
        >
          Add Expense
        </button>
      </div>
    );
  }

  return (
    <div className="cu-card" style={{ padding: 0, overflow: 'hidden' }}>
      <div className="cu-expenses-table-wrap">
        <table className="cu-expenses-table">
          <thead>
            <tr>
              <th>Description</th>
              <th>Date</th>
              <th>Split Type</th>
              <th>Paid By</th>
              <th>Total Amount</th>
              <th>Actions</th>
            </tr>
          </thead>
          <tbody>
            {expenses.map((expense) => (
              <tr key={expense.id}>
                <td>
                  <strong>{expense.description}</strong>
                  <div className="cu-expenses-hint">
                    {expense.splits.length}{' '}
                    {expense.splits.length === 1 ? 'participant' : 'participants'}
                  </div>
                </td>
                <td>{expense.expenseDate}</td>
                <td>
                  <span className="cu-badge cu-badge--primary">
                    {SPLIT_TYPE_LABELS[expense.splitType]}
                  </span>
                </td>
                <td>
                  <span className="cu-mono" title={expense.paidByUserId}>
                    {formatUserDisplay(expense.paidByUserId, members)}
                  </span>
                </td>
                <td className="cu-expenses-amount-cell">
                  {formatApiAmountAsRupees(expense.totalAmount)}
                </td>
                <td>
                  <div className="cu-expenses-actions">
                    <button
                      type="button"
                      className="cu-btn cu-btn--sm"
                      onClick={() => onView(expense.id)}
                    >
                      View
                    </button>
                    <button
                      type="button"
                      className="cu-btn cu-btn--sm"
                      onClick={() => onEdit(expense.id)}
                    >
                      Edit
                    </button>
                    <button
                      type="button"
                      className="cu-btn cu-btn--sm cu-btn--danger"
                      onClick={() => onDelete(expense)}
                    >
                      Delete
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  );
}
