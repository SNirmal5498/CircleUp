import { useState, type FormEvent } from 'react';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { formatMemberFallbackLabel } from '../api/expenseApi';
import type {
  CreateSettlementRequest,
  DebtTransferResponse,
  ExpenseMemberOption,
  ParticipantBalanceResponse,
} from '../types/expense';
import {
  formatMinorUnitsToDecimal,
  formatPaiseAsRupees,
  parseRupeesToPaise,
  parseSignedRupeesToPaise,
} from '../utils/money';
import {
  validateSettlementForm,
  type SettlementFormErrors,
  type SettlementFormValues,
} from '../utils/validation';

interface RecordSettlementModalProps {
  isOpen: boolean;
  groupId: string;
  groupName?: string;
  initialTransfer: DebtTransferResponse | null;
  balances: readonly ParticipantBalanceResponse[];
  members?: readonly ExpenseMemberOption[];
  submitError: string | null;
  isSubmitting: boolean;
  onClose: () => void;
  onSubmit: (payload: CreateSettlementRequest) => Promise<void> | void;
}

function formatAmountForInput(value: number | string | undefined): string {
  if (value === undefined) {
    return '';
  }
  const paise = parseRupeesToPaise(value);
  return paise !== null ? formatMinorUnitsToDecimal(paise) : String(value);
}

function computeMaxSettleablePaise(
  fromUserId: string,
  toUserId: string,
  balances: readonly ParticipantBalanceResponse[],
): bigint | null {
  if (!fromUserId.trim() || !toUserId.trim()) {
    return null;
  }
  const from = balances.find(
    (b) => b.userId.toLowerCase() === fromUserId.trim().toLowerCase(),
  );
  const to = balances.find(
    (b) => b.userId.toLowerCase() === toUserId.trim().toLowerCase(),
  );
  if (!from || !to) {
    return null;
  }
  const fromNet = parseSignedRupeesToPaise(from.netBalance);
  const toNet = parseSignedRupeesToPaise(to.netBalance);
  if (fromNet === null || toNet === null || fromNet >= 0n || toNet <= 0n) {
    return null;
  }
  const debtorOwes = -fromNet;
  return debtorOwes < toNet ? debtorOwes : toNet;
}

interface SettlementFormBodyProps {
  groupId: string;
  groupName?: string;
  initialTransfer: DebtTransferResponse | null;
  balances: readonly ParticipantBalanceResponse[];
  members?: readonly ExpenseMemberOption[];
  submitError: string | null;
  isSubmitting: boolean;
  onClose: () => void;
  onSubmit: (payload: CreateSettlementRequest) => Promise<void> | void;
}

function SettlementFormBody({
  groupId,
  groupName,
  initialTransfer,
  balances,
  members,
  submitError,
  isSubmitting,
  onClose,
  onSubmit,
}: SettlementFormBodyProps) {
  const defaultDebtor =
    initialTransfer?.fromUserId ??
    balances.find((b) => b.status === 'DEBTOR')?.userId ??
    '';
  const defaultCreditor =
    initialTransfer?.toUserId ??
    balances.find((b) => b.status === 'CREDITOR')?.userId ??
    '';

  const [values, setValues] = useState<SettlementFormValues>({
    groupId,
    fromUserId: defaultDebtor,
    toUserId: defaultCreditor,
    amount: formatAmountForInput(initialTransfer?.amount),
    note: '',
  });
  const [errors, setErrors] = useState<SettlementFormErrors>({});
  const [hasAttemptedSubmit, setHasAttemptedSubmit] = useState(false);

  const selectableUsers = Array.from(
    new Set([
      ...balances.map((b) => b.userId),
      ...(members?.map((m) => m.id) ?? []),
    ]),
  );
  const hasMemberChoices = selectableUsers.length > 0;
  const maxAllowedPaise = computeMaxSettleablePaise(
    values.fromUserId,
    values.toUserId,
    balances,
  );

  function userOptionLabel(userId: string): string {
    const member = members?.find(
      (item) => item.id.toLowerCase() === userId.toLowerCase(),
    );
    const bal = balances.find(
      (item) => item.userId.toLowerCase() === userId.toLowerCase(),
    );
    const base = member?.label || member?.email || formatMemberFallbackLabel(userId);
    if (!bal) {
      return base;
    }
    return `${base} (Net: ${formatPaiseAsRupees(parseSignedRupeesToPaise(bal.netBalance) ?? 0n)})`;
  }

  function updateValues(
    updater: (prev: SettlementFormValues) => SettlementFormValues,
  ) {
    setValues((prev) => {
      const next = updater(prev);
      if (hasAttemptedSubmit) {
        const nextMax = computeMaxSettleablePaise(
          next.fromUserId,
          next.toUserId,
          balances,
        );
        setErrors(validateSettlementForm(next, nextMax).errors);
      }
      return next;
    });
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setHasAttemptedSubmit(true);

    const validation = validateSettlementForm(values, maxAllowedPaise);
    setErrors(validation.errors);
    if (!validation.isValid || !validation.requestPayload) {
      return;
    }

    await onSubmit(validation.requestPayload);
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      {submitError && (
        <div style={{ marginBottom: '1rem' }}>
          <StatusNotice
            title="Could Not Record Settlement"
            message={submitError}
            tone="danger"
          />
        </div>
      )}

      <div className="cu-expenses-form-grid">
        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="settlement-group-id">
            Group<span className="cu-expenses-required">*</span>
          </label>
          <input
            id="settlement-group-id"
            type="text"
            className="cu-expenses-input"
            value={groupName?.trim() || 'Selected group'}
            disabled
          />
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="settlement-from-user">
            Paid By (Debtor)<span className="cu-expenses-required">*</span>
          </label>
          {hasMemberChoices ? (
            <select
              id="settlement-from-user"
              className={`cu-expenses-select${errors.fromUserId ? ' cu-expenses-input--error' : ''}`}
              value={values.fromUserId}
              onChange={(e) =>
                updateValues((prev) => ({ ...prev, fromUserId: e.target.value }))
              }
              disabled={isSubmitting}
            >
              <option value="">Select debtor</option>
              {selectableUsers.map((userId) => (
                <option key={userId} value={userId}>
                  {userOptionLabel(userId)}
                </option>
              ))}
            </select>
          ) : (
            <input
              id="settlement-from-user"
              type="text"
              className={`cu-expenses-input cu-mono${errors.fromUserId ? ' cu-expenses-input--error' : ''}`}
              value={values.fromUserId}
              onChange={(e) =>
                updateValues((prev) => ({ ...prev, fromUserId: e.target.value }))
              }
              placeholder="Debtor User UUID"
              disabled={isSubmitting}
            />
          )}
          {errors.fromUserId && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.fromUserId}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="settlement-to-user">
            Paid To (Creditor)<span className="cu-expenses-required">*</span>
          </label>
          {hasMemberChoices ? (
            <select
              id="settlement-to-user"
              className={`cu-expenses-select${errors.toUserId ? ' cu-expenses-input--error' : ''}`}
              value={values.toUserId}
              onChange={(e) =>
                updateValues((prev) => ({ ...prev, toUserId: e.target.value }))
              }
              disabled={isSubmitting}
            >
              <option value="">Select creditor</option>
              {selectableUsers.map((userId) => (
                <option key={userId} value={userId}>
                  {userOptionLabel(userId)}
                </option>
              ))}
            </select>
          ) : (
            <input
              id="settlement-to-user"
              type="text"
              className={`cu-expenses-input cu-mono${errors.toUserId ? ' cu-expenses-input--error' : ''}`}
              value={values.toUserId}
              onChange={(e) =>
                updateValues((prev) => ({ ...prev, toUserId: e.target.value }))
              }
              placeholder="Creditor User UUID"
              disabled={isSubmitting}
            />
          )}
          {errors.toUserId && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.toUserId}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="settlement-amount">
            Settlement Amount (₹)<span className="cu-expenses-required">*</span>
          </label>
          <input
            id="settlement-amount"
            type="text"
            inputMode="decimal"
            className={`cu-expenses-input${errors.amount ? ' cu-expenses-input--error' : ''}`}
            value={values.amount}
            onChange={(e) =>
              updateValues((prev) => ({ ...prev, amount: e.target.value }))
            }
            placeholder="0.00"
            disabled={isSubmitting}
          />
          {maxAllowedPaise !== null && (
            <p className="cu-expenses-hint">
              Maximum settleable outstanding amount between selected members:{' '}
              <strong>{formatPaiseAsRupees(maxAllowedPaise)}</strong>
            </p>
          )}
          {errors.amount && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.amount}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="settlement-note">
            Note (Optional)
          </label>
          <input
            id="settlement-note"
            type="text"
            maxLength={255}
            className={`cu-expenses-input${errors.note ? ' cu-expenses-input--error' : ''}`}
            value={values.note}
            onChange={(e) =>
              updateValues((prev) => ({ ...prev, note: e.target.value }))
            }
            placeholder="e.g., UPI transfer"
            disabled={isSubmitting}
          />
          {errors.note && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.note}
            </p>
          )}
        </div>
      </div>

      <div className="cu-expenses-modal-footer">
        <button
          type="button"
          className="cu-btn"
          onClick={onClose}
          disabled={isSubmitting}
        >
          Cancel
        </button>
        <button
          type="submit"
          className="cu-btn cu-btn--primary"
          disabled={isSubmitting}
        >
          {isSubmitting ? 'Recording...' : 'Confirm Settlement'}
        </button>
      </div>
    </form>
  );
}

export function RecordSettlementModal({
  isOpen,
  groupId,
  groupName,
  initialTransfer,
  balances,
  members,
  submitError,
  isSubmitting,
  onClose,
  onSubmit,
}: RecordSettlementModalProps) {
  if (!isOpen) {
    return null;
  }

  const bodyKey = `${groupId}-${initialTransfer?.fromUserId ?? ''}-${initialTransfer?.toUserId ?? ''}-${String(initialTransfer?.amount ?? '')}`;

  return (
    <div
      className="cu-expenses-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="record-settlement-title"
    >
      <div className="cu-expenses-modal cu-expenses-modal--narrow">
        <div className="cu-expenses-modal-header">
          <h2 id="record-settlement-title">Record Settlement</h2>
          <button
            type="button"
            className="cu-btn cu-btn--sm"
            onClick={onClose}
            disabled={isSubmitting}
          >
            Close
          </button>
        </div>

        <SettlementFormBody
          key={bodyKey}
          groupId={groupId}
          groupName={groupName}
          initialTransfer={initialTransfer}
          balances={balances}
          members={members}
          submitError={submitError}
          isSubmitting={isSubmitting}
          onClose={onClose}
          onSubmit={onSubmit}
        />
      </div>
    </div>
  );
}
