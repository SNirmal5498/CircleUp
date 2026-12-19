import { StatusNotice } from '../../../shared/components/StatusNotice';
import type { ExpenseResponse } from '../types/expense';
import { formatApiAmountAsRupees } from '../utils/money';

interface DeleteExpenseDialogProps {
  expense: ExpenseResponse | null;
  isDeleting: boolean;
  error: string | null;
  onCancel: () => void;
  onConfirm: () => void;
}

export function DeleteExpenseDialog({
  expense,
  isDeleting,
  error,
  onCancel,
  onConfirm,
}: DeleteExpenseDialogProps) {
  if (!expense) {
    return null;
  }

  return (
    <div
      className="cu-expenses-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="delete-expense-title"
    >
      <div className="cu-expenses-modal cu-expenses-modal--narrow">
        <div className="cu-expenses-modal-header">
          <h2 id="delete-expense-title">Delete Expense</h2>
        </div>

        <p style={{ marginTop: 0 }}>
          Are you sure you want to delete{' '}
          <strong>{expense.description}</strong> (
          {formatApiAmountAsRupees(expense.totalAmount)})? This action cannot be undone.
        </p>

        {error && (
          <StatusNotice
            title="Unable to Delete Expense"
            message={error}
            tone="danger"
          />
        )}

        <div className="cu-expenses-modal-footer">
          <button
            type="button"
            className="cu-btn"
            onClick={onCancel}
            disabled={isDeleting}
          >
            Cancel
          </button>
          <button
            type="button"
            className="cu-btn cu-btn--danger"
            onClick={onConfirm}
            disabled={isDeleting}
          >
            {isDeleting ? 'Deleting...' : 'Confirm Delete'}
          </button>
        </div>
      </div>
    </div>
  );
}
