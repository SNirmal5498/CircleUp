import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatMemberFallbackLabel } from '../api/expenseApi';
import type {
  BalanceStatus,
  DebtTransferResponse,
  ExpenseMemberOption,
  GroupBalanceSummaryResponse,
  ParticipantBalanceDetailResponse,
  SimplifiedDebtsResponse,
} from '../types/expense';
import { formatApiAmountAsRupees } from '../utils/money';

interface GroupBalancesPanelProps {
  hasGroupSelected: boolean;
  isLoading: boolean;
  error: string | null;
  summary: GroupBalanceSummaryResponse | null;
  simplifiedDebts: SimplifiedDebtsResponse | null;
  selectedParticipantId: string;
  participantDetail: ParticipantBalanceDetailResponse | null;
  isLoadingParticipantDetail: boolean;
  participantDetailError: string | null;
  members?: readonly ExpenseMemberOption[];
  onSelectParticipant: (userId: string) => void;
  onStartSettle: (transfer?: DebtTransferResponse) => void;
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

function statusBadgeClass(status: BalanceStatus): string {
  switch (status) {
    case 'CREDITOR':
      return 'cu-badge cu-badge--success';
    case 'DEBTOR':
      return 'cu-badge cu-badge--warning';
    case 'SETTLED':
      return 'cu-badge cu-badge--primary';
  }
}

function statusLabel(status: BalanceStatus): string {
  switch (status) {
    case 'CREDITOR':
      return 'Owed Money';
    case 'DEBTOR':
      return 'Owes Money';
    case 'SETTLED':
      return 'Settled';
  }
}

export function GroupBalancesPanel({
  hasGroupSelected,
  isLoading,
  error,
  summary,
  simplifiedDebts,
  selectedParticipantId,
  participantDetail,
  isLoadingParticipantDetail,
  participantDetailError,
  members,
  onSelectParticipant,
  onStartSettle,
}: GroupBalancesPanelProps) {
  if (!hasGroupSelected) {
    return (
      <div className="cu-card cu-expenses-empty">
        <h2 style={{ margin: 0, fontSize: '1.125rem' }}>No group selected</h2>
        <p className="cu-muted" style={{ margin: 0, maxWidth: '46ch' }}>
          Select or load a group to inspect participant balances and simplified debts.
        </p>
      </div>
    );
  }

  if (isLoading) {
    return (
      <div className="cu-card" role="status" aria-live="polite">
        <p className="cu-muted" style={{ margin: 0 }}>
          Calculating group balances and simplified debts...
        </p>
      </div>
    );
  }

  if (error) {
    return (
      <StatusNotice
        title="Unable to Load Group Balances"
        message={error}
        tone="danger"
      />
    );
  }

  if (!summary) {
    return null;
  }

  const debts = simplifiedDebts?.debts ?? summary.whoOwesWhom;
  const selectableUsers = Array.from(
    new Set([
      ...summary.balances.map((b) => b.userId),
      ...(members?.map((m) => m.id) ?? []),
    ]),
  );

  return (
    <div className="cu-expenses-section-stack">
      <div className="cu-expenses-summary-grid">
        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Total Group Expenses</p>
          <p className="cu-expenses-stat-value">
            {formatApiAmountAsRupees(summary.totalExpenseAmount)}
          </p>
        </div>
        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Total Settled</p>
          <p className="cu-expenses-stat-value">
            {formatApiAmountAsRupees(summary.totalSettledAmount)}
          </p>
        </div>
        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Net Balance Sum</p>
          <p className="cu-expenses-stat-value">
            {formatApiAmountAsRupees(summary.netBalanceSum)}
          </p>
        </div>
        <div className="cu-expenses-stat-card">
          <p className="cu-expenses-stat-label">Simplified Transfers</p>
          <p className="cu-expenses-stat-value">
            {simplifiedDebts ? simplifiedDebts.transactionCount : debts.length}
          </p>
          {simplifiedDebts && (
            <p className="cu-expenses-hint" style={{ marginTop: '0.25rem' }}>
              Outstanding: {formatApiAmountAsRupees(simplifiedDebts.totalDebtAmount)}
            </p>
          )}
        </div>
      </div>

      <section className="cu-card" aria-label="Simplified debts">
        <div className="cu-expenses-header" style={{ alignItems: 'center', marginBottom: '1rem' }}>
          <div>
            <h2 style={{ margin: 0, fontSize: '1.125rem' }}>
              Who Owes Whom (Simplified Debts)
            </h2>
            <p className="cu-muted" style={{ margin: '0.25rem 0 0' }}>
              Minimal transfers needed to settle all outstanding group balances.
            </p>
          </div>
          {debts.length > 0 && (
            <button
              type="button"
              className="cu-btn cu-btn--primary cu-btn--sm"
              onClick={() => onStartSettle(debts[0])}
            >
              Record Settlement
            </button>
          )}
        </div>

        {debts.length === 0 ? (
          <StatusNotice
            title="All Settled"
            message="No outstanding debts remain in this group."
            tone="neutral"
          />
        ) : (
          <ul className="cu-expenses-debt-list">
            {debts.map((debt) => (
              <li
                key={`${debt.fromUserId}-${debt.toUserId}`}
                className="cu-expenses-debt-item"
              >
                <div>
                  <span className="cu-mono" title={debt.fromUserId}>
                    {formatUserDisplay(debt.fromUserId, members)}
                  </span>{' '}
                  <span className="cu-muted">owes</span>{' '}
                  <span className="cu-mono" title={debt.toUserId}>
                    {formatUserDisplay(debt.toUserId, members)}
                  </span>
                </div>
                <div className="cu-expenses-actions" style={{ alignItems: 'center' }}>
                  <strong className="cu-expenses-amount-cell">
                    {formatApiAmountAsRupees(debt.amount)}
                  </strong>
                  <button
                    type="button"
                    className="cu-btn cu-btn--primary cu-btn--sm"
                    onClick={() => onStartSettle(debt)}
                  >
                    Settle
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>

      <section className="cu-card" style={{ padding: 0, overflow: 'hidden' }} aria-label="Participant balances">
        <div style={{ padding: '1rem 1.5rem', borderBottom: '1px solid var(--cu-color-border)' }}>
          <h2 style={{ margin: 0, fontSize: '1.125rem' }}>Participant Balances</h2>
        </div>

        {summary.balances.length === 0 ? (
          <div className="cu-expenses-empty">
            <p className="cu-muted" style={{ margin: 0 }}>
              No expense or settlement activity recorded for this group yet.
            </p>
          </div>
        ) : (
          <div className="cu-expenses-table-wrap">
            <table className="cu-expenses-table">
              <thead>
                <tr>
                  <th>Participant</th>
                  <th>Total Paid</th>
                  <th>Total Share</th>
                  <th>Settled Paid</th>
                  <th>Settled Received</th>
                  <th>Net Balance</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {summary.balances.map((entry) => (
                  <tr key={entry.userId}>
                    <td className="cu-mono" title={entry.userId}>
                      {formatUserDisplay(entry.userId, members)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(entry.totalPaid)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(entry.totalShare)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(entry.totalSettlementsPaid)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(entry.totalSettlementsReceived)}
                    </td>
                    <td className="cu-expenses-amount-cell">
                      {formatApiAmountAsRupees(entry.netBalance)}
                    </td>
                    <td>
                      <span className={statusBadgeClass(entry.status)}>
                        {statusLabel(entry.status)}
                      </span>
                    </td>
                    <td>
                      <button
                        type="button"
                        className="cu-btn cu-btn--sm"
                        onClick={() => onSelectParticipant(entry.userId)}
                      >
                        Details
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>

      <section className="cu-card" aria-label="Individual participant balance">
        <div className="cu-expenses-toolbar" style={{ marginBottom: '1rem' }}>
          <div className="cu-expenses-field cu-expenses-field--grow">
            <label className="cu-expenses-label" htmlFor="participant-balance-select">
              Individual Participant Balance
            </label>
            <select
              id="participant-balance-select"
              className="cu-expenses-select"
              value={selectedParticipantId}
              onChange={(e) => onSelectParticipant(e.target.value)}
            >
              <option value="">Select a participant</option>
              {selectableUsers.map((userId) => (
                <option key={userId} value={userId}>
                  {formatUserDisplay(userId, members)}
                </option>
              ))}
            </select>
          </div>
        </div>

        {isLoadingParticipantDetail && (
          <p className="cu-muted" role="status">
            Loading participant balance details...
          </p>
        )}

        {participantDetailError && (
          <StatusNotice
            title="Unable to Load Participant Balance"
            message={participantDetailError}
            tone="danger"
          />
        )}

        {!isLoadingParticipantDetail &&
          !participantDetailError &&
          participantDetail && (
            <div className="cu-expenses-participant-detail">
              <div className="cu-expenses-meta-grid">
                <div className="cu-expenses-meta-item">
                  <dt>Participant</dt>
                  <dd className="cu-mono">
                    {formatUserDisplay(participantDetail.userId, members)}
                  </dd>
                </div>
                <div className="cu-expenses-meta-item">
                  <dt>Net Balance</dt>
                  <dd className="cu-expenses-amount-cell">
                    {formatApiAmountAsRupees(participantDetail.netBalance)}
                  </dd>
                </div>
                <div className="cu-expenses-meta-item">
                  <dt>Status</dt>
                  <dd>
                    <span className={statusBadgeClass(participantDetail.status)}>
                      {statusLabel(participantDetail.status)}
                    </span>
                  </dd>
                </div>
              </div>

              <div className="cu-expenses-form-grid">
                <div>
                  <h3 style={{ margin: '0 0 0.5rem', fontSize: '0.95rem' }}>
                    Owes ({participantDetail.owes.length})
                  </h3>
                  {participantDetail.owes.length === 0 ? (
                    <p className="cu-muted" style={{ margin: 0 }}>
                      Does not owe anyone.
                    </p>
                  ) : (
                    <ul className="cu-expenses-recent-list">
                      {participantDetail.owes.map((debt) => (
                        <li
                          key={`${debt.fromUserId}-${debt.toUserId}`}
                          className="cu-expenses-recent-item"
                        >
                          <span className="cu-mono">
                            To {formatUserDisplay(debt.toUserId, members)}
                          </span>
                          <span className="cu-expenses-amount-cell">
                            {formatApiAmountAsRupees(debt.amount)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>

                <div>
                  <h3 style={{ margin: '0 0 0.5rem', fontSize: '0.95rem' }}>
                    Owed By ({participantDetail.owedBy.length})
                  </h3>
                  {participantDetail.owedBy.length === 0 ? (
                    <p className="cu-muted" style={{ margin: 0 }}>
                      No one owes this participant.
                    </p>
                  ) : (
                    <ul className="cu-expenses-recent-list">
                      {participantDetail.owedBy.map((debt) => (
                        <li
                          key={`${debt.fromUserId}-${debt.toUserId}`}
                          className="cu-expenses-recent-item"
                        >
                          <span className="cu-mono">
                            From {formatUserDisplay(debt.fromUserId, members)}
                          </span>
                          <span className="cu-expenses-amount-cell">
                            {formatApiAmountAsRupees(debt.amount)}
                          </span>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              </div>
            </div>
          )}
      </section>
    </div>
  );
}
