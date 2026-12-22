import { useState, type FormEvent } from 'react';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import {
  SPLIT_TYPES,
  type ExpenseMemberOption,
  type ExpenseRequest,
  type ExpenseResponse,
  type GroupSummaryOption,
  type SplitType,
} from '../types/expense';
import { formatMemberFallbackLabel } from '../api/expenseApi';
import {
  computeEqualSplitPreview,
  formatBasisPointsAsPercent,
  formatMinorUnitsToDecimal,
  formatPaiseAsRupees,
  FULL_PERCENTAGE_BASIS_POINTS,
  parsePercentageToBasisPoints,
  parseRupeesToPaise,
  sumBigInts,
} from '../utils/money';
import {
  validateExpenseForm,
  type ExpenseFormErrors,
  type ExpenseFormValues,
  type ParticipantFormRow,
} from '../utils/validation';

interface ExpenseFormModalProps {
  isOpen: boolean;
  mode: 'create' | 'edit';
  initialGroupId: string;
  groupName?: string;
  groups?: readonly GroupSummaryOption[];
  currentUserId?: string;
  members?: readonly ExpenseMemberOption[];
  initialExpense: ExpenseResponse | null;
  isLoadingInitial: boolean;
  loadError: string | null;
  submitError: string | null;
  isSubmitting: boolean;
  onGroupChange?: (groupId: string) => void;
  onClose: () => void;
  onSubmit: (payload: ExpenseRequest) => Promise<void> | void;
}

const SPLIT_TYPE_META: Record<
  SplitType,
  { label: string; helper: string }
> = {
  EQUAL: {
    label: 'Equal',
    helper: 'Total is divided equally in exact paise across all participants.',
  },
  FIXED: {
    label: 'Fixed Amount',
    helper: 'Specify an exact ₹ amount for each participant summing to the total.',
  },
  PERCENTAGE: {
    label: 'Percentage',
    helper: 'Specify percentages (0.00–100.00%) for each participant summing to 100.00%.',
  },
  CUSTOM: {
    label: 'Custom',
    helper: 'Manually assign custom ₹ shares for each participant summing to the total.',
  },
};

function getTodayIsoDate(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, '0');
  const day = String(now.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function formatApiDecimalForInput(value: number | string | null | undefined): string {
  if (value === null || value === undefined) {
    return '';
  }
  const paise = parseRupeesToPaise(value);
  if (paise !== null) {
    return formatMinorUnitsToDecimal(paise);
  }
  return String(value);
}

function formatApiPercentForInput(value: number | string | null | undefined): string {
  if (value === null || value === undefined) {
    return '';
  }
  const bps = parsePercentageToBasisPoints(value);
  if (bps !== null) {
    return formatMinorUnitsToDecimal(bps);
  }
  return String(value);
}

function buildInitialValues(
  mode: 'create' | 'edit',
  initialGroupId: string,
  currentUserId: string | undefined,
  initialExpense: ExpenseResponse | null,
  members?: readonly ExpenseMemberOption[],
): ExpenseFormValues {
  if (mode === 'edit' && initialExpense) {
    const participants: ParticipantFormRow[] = initialExpense.splits.map(
      (split, index) => ({
        rowKey: split.id || `row-${index}`,
        userId: split.userId,
        amount:
          initialExpense.splitType === 'FIXED' ||
          initialExpense.splitType === 'CUSTOM'
            ? formatApiDecimalForInput(split.shareAmount)
            : '',
        percentage:
          initialExpense.splitType === 'PERCENTAGE'
            ? formatApiPercentForInput(split.sharePercentage)
            : '',
      }),
    );

    return {
      groupId: initialExpense.groupId,
      description: initialExpense.description,
      totalAmount: formatApiDecimalForInput(initialExpense.totalAmount),
      splitType: initialExpense.splitType,
      paidByUserId: initialExpense.paidByUserId,
      expenseDate: initialExpense.expenseDate,
      participants:
        participants.length > 0
          ? participants
          : [{ rowKey: 'row-0', userId: '', amount: '', percentage: '' }],
    };
  }

  const defaultUserId = currentUserId?.trim() ?? '';
  const initialParticipants: ParticipantFormRow[] =
    members && members.length > 0
      ? members.map((member, index) => ({
          rowKey: `row-${index}`,
          userId: member.id,
          amount: '',
          percentage: '',
        }))
      : [
          {
            rowKey: 'row-0',
            userId: defaultUserId,
            amount: '',
            percentage: '',
          },
        ];

  return {
    groupId: initialGroupId,
    description: '',
    totalAmount: '',
    splitType: 'EQUAL',
    paidByUserId: defaultUserId,
    expenseDate: getTodayIsoDate(),
    participants: initialParticipants,
  };
}

interface ExpenseFormBodyProps {
  mode: 'create' | 'edit';
  initialGroupId: string;
  groupName?: string;
  groups?: readonly GroupSummaryOption[];
  currentUserId?: string;
  members?: readonly ExpenseMemberOption[];
  initialExpense: ExpenseResponse | null;
  submitError: string | null;
  isSubmitting: boolean;
  onGroupChange?: (groupId: string) => void;
  onClose: () => void;
  onSubmit: (payload: ExpenseRequest) => Promise<void> | void;
}

function ExpenseFormBody({
  mode,
  initialGroupId,
  groupName,
  groups,
  currentUserId,
  members,
  initialExpense,
  submitError,
  isSubmitting,
  onGroupChange,
  onClose,
  onSubmit,
}: ExpenseFormBodyProps) {
  const [values, setValues] = useState<ExpenseFormValues>(() =>
    buildInitialValues(mode, initialGroupId, currentUserId, initialExpense, members),
  );
  const [nextRowNumber, setNextRowNumber] = useState<number>(() =>
    Math.max(values.participants.length, 1),
  );
  const [errors, setErrors] = useState<ExpenseFormErrors>({
    participantRows: {},
  });
  const [hasAttemptedSubmit, setHasAttemptedSubmit] = useState(false);

  const totalPaise = parseRupeesToPaise(values.totalAmount);
  const equalPreviewShares =
    values.splitType === 'EQUAL' &&
    totalPaise !== null &&
    totalPaise > 0n &&
    values.participants.length > 0
      ? computeEqualSplitPreview(totalPaise, values.participants.length)
      : [];

  const allocatedAmountPaise = sumBigInts(
    values.participants.map(
      (row) => parseRupeesToPaise(row.amount) ?? 0n,
    ),
  );
  const allocatedBps = sumBigInts(
    values.participants.map(
      (row) => parsePercentageToBasisPoints(row.percentage) ?? 0n,
    ),
  );

  function updateValues(updater: (prev: ExpenseFormValues) => ExpenseFormValues) {
    setValues((prev) => {
      const next = updater(prev);
      if (hasAttemptedSubmit) {
        setErrors(validateExpenseForm(next).errors);
      }
      return next;
    });
  }

  function handleAddParticipant() {
    const rowKey = `row-${nextRowNumber}`;
    setNextRowNumber((n) => n + 1);
    updateValues((prev) => ({
      ...prev,
      participants: [
        ...prev.participants,
        { rowKey, userId: '', amount: '', percentage: '' },
      ],
    }));
  }

  function handleAddAllMembers() {
    if (!members || members.length === 0) {
      return;
    }
    const existingIds = new Set(
      values.participants.map((row) => row.userId.trim().toLowerCase()),
    );
    const additions: ParticipantFormRow[] = [];
    let counter = nextRowNumber;

    for (const member of members) {
      if (!existingIds.has(member.id.toLowerCase())) {
        additions.push({
          rowKey: `row-${counter++}`,
          userId: member.id,
          amount: '',
          percentage: '',
        });
      }
    }

    if (additions.length === 0) {
      return;
    }

    setNextRowNumber(counter);
    updateValues((prev) => ({
      ...prev,
      participants: [...prev.participants, ...additions],
    }));
  }

  function handleRemoveParticipant(rowKey: string) {
    updateValues((prev) => ({
      ...prev,
      participants: prev.participants.filter((row) => row.rowKey !== rowKey),
    }));
  }

  function handleParticipantChange(
    rowKey: string,
    field: 'userId' | 'amount' | 'percentage',
    nextValue: string,
  ) {
    updateValues((prev) => ({
      ...prev,
      participants: prev.participants.map((row) =>
        row.rowKey === rowKey ? { ...row, [field]: nextValue } : row,
      ),
    }));
  }

  async function handleFormSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setHasAttemptedSubmit(true);

    const validation = validateExpenseForm(values);
    setErrors(validation.errors);
    if (!validation.isValid || !validation.requestPayload) {
      return;
    }

    await onSubmit(validation.requestPayload);
  }

  const hasMemberOptions = Boolean(members && members.length > 0);
  const hasGroupChoices = Boolean(groups && groups.length > 0);
  const resolvedGroupName =
    groupName?.trim() ||
    groups?.find((g) => g.groupId === values.groupId)?.name?.trim() ||
    '';
  const isAmountSplit =
    values.splitType === 'FIXED' || values.splitType === 'CUSTOM';

  function memberOptionLabel(member: ExpenseMemberOption): string {
    return member.label?.trim() || member.email?.trim() || formatMemberFallbackLabel(member.id);
  }

  return (
    <form onSubmit={handleFormSubmit} noValidate>
      {submitError && (
        <div style={{ marginBottom: '1rem' }}>
          <StatusNotice
            title="Could Not Save Expense"
            message={submitError}
            tone="danger"
          />
        </div>
      )}

      <div className="cu-expenses-form-grid">
        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="expense-group-id">
            Group<span className="cu-expenses-required">*</span>
          </label>
          {mode === 'edit' ? (
            <input
              id="expense-group-id"
              type="text"
              className="cu-expenses-input"
              value={resolvedGroupName || 'Selected group'}
              disabled
            />
          ) : hasGroupChoices ? (
            <select
              id="expense-group-id"
              className={`cu-expenses-select${errors.groupId ? ' cu-expenses-input--error' : ''}`}
              value={values.groupId}
              onChange={(e) => {
                const nextGroupId = e.target.value;
                updateValues((prev) => ({ ...prev, groupId: nextGroupId }));
                onGroupChange?.(nextGroupId);
              }}
              disabled={isSubmitting}
            >
              <option value="">Select a group</option>
              {groups?.map((group) => (
                <option key={group.groupId} value={group.groupId}>
                  {group.name}
                </option>
              ))}
            </select>
          ) : (
            <input
              id="expense-group-id"
              type="text"
              className={`cu-expenses-input${errors.groupId ? ' cu-expenses-input--error' : ''}`}
              value={resolvedGroupName || (values.groupId ? 'Selected group' : '')}
              placeholder="Select a group from the Expenses page"
              readOnly
              disabled={isSubmitting}
            />
          )}
          {mode === 'edit' && (
            <p className="cu-expenses-hint">
              Group cannot be changed when editing an existing expense.
            </p>
          )}
          {errors.groupId && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.groupId}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="expense-description">
            Description<span className="cu-expenses-required">*</span>
          </label>
          <input
            id="expense-description"
            type="text"
            maxLength={255}
            className={`cu-expenses-input${errors.description ? ' cu-expenses-input--error' : ''}`}
            value={values.description}
            onChange={(e) =>
              updateValues((prev) => ({ ...prev, description: e.target.value }))
            }
            placeholder="e.g., Team dinner or cab fare"
            disabled={isSubmitting}
          />
          {errors.description && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.description}
            </p>
          )}
        </div>

        <div className="cu-expenses-field">
          <label className="cu-expenses-label" htmlFor="expense-total-amount">
            Total Amount (₹)<span className="cu-expenses-required">*</span>
          </label>
          <input
            id="expense-total-amount"
            type="text"
            inputMode="decimal"
            className={`cu-expenses-input${errors.totalAmount ? ' cu-expenses-input--error' : ''}`}
            value={values.totalAmount}
            onChange={(e) =>
              updateValues((prev) => ({ ...prev, totalAmount: e.target.value }))
            }
            placeholder="0.00"
            disabled={isSubmitting}
          />
          {errors.totalAmount && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.totalAmount}
            </p>
          )}
        </div>

        <div className="cu-expenses-field">
          <label className="cu-expenses-label" htmlFor="expense-date">
            Expense Date<span className="cu-expenses-required">*</span>
          </label>
          <input
            id="expense-date"
            type="date"
            className={`cu-expenses-input${errors.expenseDate ? ' cu-expenses-input--error' : ''}`}
            value={values.expenseDate}
            onChange={(e) =>
              updateValues((prev) => ({ ...prev, expenseDate: e.target.value }))
            }
            disabled={isSubmitting}
          />
          {errors.expenseDate && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.expenseDate}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <label className="cu-expenses-label" htmlFor="expense-paid-by">
            Paid By User<span className="cu-expenses-required">*</span>
          </label>
          <select
            id="expense-paid-by"
            className={`cu-expenses-select${errors.paidByUserId ? ' cu-expenses-input--error' : ''}`}
            value={hasMemberOptions ? values.paidByUserId : ''}
            onChange={(e) =>
              updateValues((prev) => ({
                ...prev,
                paidByUserId: e.target.value,
              }))
            }
            disabled={isSubmitting || !hasMemberOptions}
          >
            <option value="">
              {!values.groupId
                ? 'Select a group first'
                : !hasMemberOptions
                  ? 'Loading group members...'
                  : 'Select member who paid'}
            </option>
            {members?.map((member) => (
              <option key={member.id} value={member.id}>
                {memberOptionLabel(member)}
              </option>
            ))}
          </select>
          {errors.paidByUserId && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.paidByUserId}
            </p>
          )}
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <span className="cu-expenses-label">
            Split Type<span className="cu-expenses-required">*</span>
          </span>
          <div className="cu-expenses-split-tabs" role="radiogroup" aria-label="Split Type">
            {SPLIT_TYPES.map((type) => {
              const active = values.splitType === type;
              return (
                <button
                  key={type}
                  type="button"
                  role="radio"
                  aria-checked={active}
                  className={`cu-expenses-split-tab${active ? ' cu-expenses-split-tab--active' : ''}`}
                  onClick={() =>
                    updateValues((prev) => ({ ...prev, splitType: type }))
                  }
                  disabled={isSubmitting}
                >
                  {SPLIT_TYPE_META[type].label}
                </button>
              );
            })}
          </div>
          <p className="cu-expenses-hint">
            {SPLIT_TYPE_META[values.splitType].helper}
          </p>
        </div>

        <div className="cu-expenses-field cu-expenses-form-full">
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: '0.5rem',
              flexWrap: 'wrap',
            }}
          >
            <span className="cu-expenses-label">
              Participants<span className="cu-expenses-required">*</span>
            </span>
            <div style={{ display: 'flex', gap: '0.5rem' }}>
              {hasMemberOptions && (
                <button
                  type="button"
                  className="cu-btn cu-btn--sm"
                  onClick={handleAddAllMembers}
                  disabled={isSubmitting}
                >
                  Add All Group Members
                </button>
              )}
              <button
                type="button"
                className="cu-btn cu-btn--sm"
                onClick={handleAddParticipant}
                disabled={isSubmitting}
              >
                + Add Participant
              </button>
            </div>
          </div>

          <div className="cu-expenses-participants-box">
            {values.participants.map((row, index) => {
              const rowError = errors.participantRows[row.rowKey] ?? {};
              return (
                <div
                  key={row.rowKey}
                  className={`cu-expenses-participant-row${
                    values.splitType === 'EQUAL'
                      ? ' cu-expenses-participant-row--equal'
                      : ''
                  }`}
                >
                  <div className="cu-expenses-field">
                    <label
                      className="cu-expenses-label"
                      htmlFor={`participant-user-${row.rowKey}`}
                    >
                      Participant {index + 1}
                    </label>
                    <select
                      id={`participant-user-${row.rowKey}`}
                      className={`cu-expenses-select${rowError.userId ? ' cu-expenses-input--error' : ''}`}
                      value={hasMemberOptions ? row.userId : ''}
                      onChange={(e) =>
                        handleParticipantChange(
                          row.rowKey,
                          'userId',
                          e.target.value,
                        )
                      }
                      disabled={isSubmitting || !hasMemberOptions}
                    >
                      <option value="">
                        {!values.groupId
                          ? 'Select a group first'
                          : !hasMemberOptions
                            ? 'Loading group members...'
                            : 'Select member'}
                      </option>
                      {members?.map((member) => {
                        const selectedElsewhere = values.participants.some(
                          (other) =>
                            other.rowKey !== row.rowKey &&
                            other.userId.trim().toLowerCase() ===
                              member.id.toLowerCase(),
                        );
                        return (
                          <option
                            key={member.id}
                            value={member.id}
                            disabled={selectedElsewhere}
                          >
                            {memberOptionLabel(member)}
                          </option>
                        );
                      })}
                    </select>
                    {rowError.userId && (
                      <p className="cu-expenses-error-text" role="alert">
                        {rowError.userId}
                      </p>
                    )}
                  </div>

                  {values.splitType === 'EQUAL' && (
                    <div className="cu-expenses-value-col">
                      <span className="cu-expenses-label">Equal Share</span>
                      <p
                        className="cu-expenses-hint"
                        style={{ marginTop: '0.5rem', fontWeight: 600 }}
                      >
                        {equalPreviewShares[index] !== undefined
                          ? formatPaiseAsRupees(equalPreviewShares[index])
                          : '—'}
                      </p>
                    </div>
                  )}

                  {isAmountSplit && (
                    <div className="cu-expenses-field cu-expenses-value-col">
                      <label
                        className="cu-expenses-label"
                        htmlFor={`participant-amount-${row.rowKey}`}
                      >
                        Amount (₹)
                      </label>
                      <input
                        id={`participant-amount-${row.rowKey}`}
                        type="text"
                        inputMode="decimal"
                        className={`cu-expenses-input${rowError.amount ? ' cu-expenses-input--error' : ''}`}
                        value={row.amount}
                        onChange={(e) =>
                          handleParticipantChange(
                            row.rowKey,
                            'amount',
                            e.target.value,
                          )
                        }
                        placeholder="0.00"
                        disabled={isSubmitting}
                      />
                      {rowError.amount && (
                        <p className="cu-expenses-error-text" role="alert">
                          {rowError.amount}
                        </p>
                      )}
                    </div>
                  )}

                  {values.splitType === 'PERCENTAGE' && (
                    <div className="cu-expenses-field cu-expenses-value-col">
                      <label
                        className="cu-expenses-label"
                        htmlFor={`participant-pct-${row.rowKey}`}
                      >
                        Percentage (%)
                      </label>
                      <input
                        id={`participant-pct-${row.rowKey}`}
                        type="text"
                        inputMode="decimal"
                        className={`cu-expenses-input${rowError.percentage ? ' cu-expenses-input--error' : ''}`}
                        value={row.percentage}
                        onChange={(e) =>
                          handleParticipantChange(
                            row.rowKey,
                            'percentage',
                            e.target.value,
                          )
                        }
                        placeholder="0.00"
                        disabled={isSubmitting}
                      />
                      {rowError.percentage && (
                        <p className="cu-expenses-error-text" role="alert">
                          {rowError.percentage}
                        </p>
                      )}
                    </div>
                  )}

                  <div style={{ alignSelf: 'center' }}>
                    <button
                      type="button"
                      className="cu-btn cu-btn--sm"
                      onClick={() => handleRemoveParticipant(row.rowKey)}
                      disabled={isSubmitting || values.participants.length <= 1}
                      aria-label={`Remove participant ${index + 1}`}
                    >
                      Remove
                    </button>
                  </div>
                </div>
              );
            })}

            {isAmountSplit && (
              <div className="cu-expenses-allocation-bar">
                <span>
                  Allocated: <strong>{formatPaiseAsRupees(allocatedAmountPaise)}</strong>
                </span>
                <span>
                  {totalPaise !== null && totalPaise > 0n ? (
                    allocatedAmountPaise === totalPaise ? (
                      <span className="cu-badge cu-badge--success">
                        Matches total {formatPaiseAsRupees(totalPaise)}
                      </span>
                    ) : allocatedAmountPaise < totalPaise ? (
                      <span className="cu-badge cu-badge--warning">
                        Remaining: {formatPaiseAsRupees(totalPaise - allocatedAmountPaise)}
                      </span>
                    ) : (
                      <span className="cu-expenses-error-text">
                        Over by {formatPaiseAsRupees(allocatedAmountPaise - totalPaise)}
                      </span>
                    )
                  ) : (
                    <span className="cu-expenses-hint">Enter a valid total amount</span>
                  )}
                </span>
              </div>
            )}

            {values.splitType === 'PERCENTAGE' && (
              <div className="cu-expenses-allocation-bar">
                <span>
                  Allocated:{' '}
                  <strong>{formatBasisPointsAsPercent(allocatedBps)}</strong>
                </span>
                <span>
                  {allocatedBps === FULL_PERCENTAGE_BASIS_POINTS ? (
                    <span className="cu-badge cu-badge--success">
                      Matches 100.00%
                    </span>
                  ) : allocatedBps < FULL_PERCENTAGE_BASIS_POINTS ? (
                    <span className="cu-badge cu-badge--warning">
                      Remaining:{' '}
                      {formatBasisPointsAsPercent(
                        FULL_PERCENTAGE_BASIS_POINTS - allocatedBps,
                      )}
                    </span>
                  ) : (
                    <span className="cu-expenses-error-text">
                      Over by{' '}
                      {formatBasisPointsAsPercent(
                        allocatedBps - FULL_PERCENTAGE_BASIS_POINTS,
                      )}
                    </span>
                  )}
                </span>
              </div>
            )}
          </div>

          {errors.participants && (
            <p className="cu-expenses-error-text" role="alert">
              {errors.participants}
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
          {isSubmitting
            ? mode === 'edit'
              ? 'Saving Changes...'
              : 'Creating Expense...'
            : mode === 'edit'
              ? 'Save Changes'
              : 'Create Expense'}
        </button>
      </div>
    </form>
  );
}

export function ExpenseFormModal({
  isOpen,
  mode,
  initialGroupId,
  groupName,
  groups,
  currentUserId,
  members,
  initialExpense,
  isLoadingInitial,
  loadError,
  submitError,
  isSubmitting,
  onGroupChange,
  onClose,
  onSubmit,
}: ExpenseFormModalProps) {
  if (!isOpen) {
    return null;
  }

  const bodyKey =
    mode === 'edit'
      ? `edit-${initialExpense?.id ?? 'loading'}-${initialExpense?.updatedAt ?? ''}`
      : `create-${initialGroupId}`;

  const canRenderForm =
    !isLoadingInitial &&
    !loadError &&
    (mode === 'create' || initialExpense !== null);

  return (
    <div
      className="cu-expenses-modal-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="expense-form-title"
    >
      <div className="cu-expenses-modal">
        <div className="cu-expenses-modal-header">
          <h2 id="expense-form-title">
            {mode === 'edit' ? 'Edit Expense' : 'Add Expense'}
          </h2>
          <button
            type="button"
            className="cu-btn cu-btn--sm"
            onClick={onClose}
            disabled={isSubmitting}
          >
            Close
          </button>
        </div>

        {isLoadingInitial && (
          <p className="cu-muted" role="status">
            Loading expense details...
          </p>
        )}

        {loadError && (
          <StatusNotice
            title="Unable to Load Expense for Editing"
            message={loadError}
            tone="danger"
          />
        )}

        {canRenderForm && (
          <ExpenseFormBody
            key={bodyKey}
            mode={mode}
            initialGroupId={initialGroupId}
            groupName={groupName}
            groups={groups}
            currentUserId={currentUserId}
            members={members}
            initialExpense={initialExpense}
            submitError={submitError}
            isSubmitting={isSubmitting}
            onGroupChange={onGroupChange}
            onClose={onClose}
            onSubmit={onSubmit}
          />
        )}
      </div>
    </div>
  );
}
