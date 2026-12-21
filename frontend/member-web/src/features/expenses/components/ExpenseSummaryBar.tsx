import type { ExpenseResponse } from '../types/expense';
import {
  formatApiAmountAsRupees,
  formatPaiseAsRupees,
  parseRupeesToPaise,
  sumBigInts,
} from '../utils/money';

interface ExpenseSummaryBarProps {
  expenses: readonly ExpenseResponse[];
  hasGroupSelected: boolean;
  onAddExpense: () => void;
}

export function ExpenseSummaryBar({
  expenses,
  hasGroupSelected,
  onAddExpense,
}: ExpenseSummaryBarProps) {
  const totalGroupPaise = sumBigInts(
    expenses.map((expense) => parseRupeesToPaise(expense.totalAmount) ?? 0n),
  );

  const recentExpenses = expenses.slice(0, 3);

  return (
    <section aria-label="Expense dashboard summary">
      <div className="cu-expenses-summary-grid">
        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Total Group Expenses</p>
          <p className="cu-expenses-stat-value" data-testid="total-group-expenses">
            {formatPaiseAsRupees(totalGroupPaise)}
          </p>
          <p className="cu-expenses-hint" style={{ marginTop: '0.25rem' }}>
            {hasGroupSelected
              ? `${expenses.length} ${expenses.length === 1 ? 'expense' : 'expenses'} recorded`
              : 'Select or enter a group ID to load totals'}
          </p>
        </div>

        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Recent Expenses</p>
          {recentExpenses.length === 0 ? (
            <p className="cu-muted" style={{ margin: '0.5rem 0 0' }}>
              {hasGroupSelected
                ? 'No recent expenses yet.'
                : 'No group loaded yet.'}
            </p>
          ) : (
            <ul className="cu-expenses-recent-list">
              {recentExpenses.map((expense) => (
                <li key={expense.id} className="cu-expenses-recent-item">
                  <span>
                    <strong>{expense.description}</strong>{' '}
                    <span className="cu-muted">({expense.expenseDate})</span>
                  </span>
                  <span className="cu-expenses-amount-cell">
                    {formatApiAmountAsRupees(expense.totalAmount)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="cu-expenses-stat-card" style={{ display: 'flex', flexDirection: 'column', justifyContent: 'space-between', gap: '0.75rem' }}>
          <div>
            <p className="cu-expenses-stat-label">Quick Action</p>
            <p className="cu-muted" style={{ margin: 0 }}>
              Record a shared group expense with equal, fixed, percentage, or custom splits.
            </p>
          </div>
          <div>
            <button
              type="button"
              className="cu-btn cu-btn--primary"
              onClick={onAddExpense}
            >
              Add Expense
            </button>
          </div>
        </div>
      </div>
    </section>
  );
}
