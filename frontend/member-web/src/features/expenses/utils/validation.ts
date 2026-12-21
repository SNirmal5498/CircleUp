import type { ApiClientError } from '../../../shared/api/apiError';
import type {
  CreateSettlementRequest,
  ExpenseRequest,
  ParticipantSplitRequest,
  SplitType,
} from '../types/expense';
import {
  formatBasisPointsAsPercent,
  formatMinorUnitsToDecimal,
  formatPaiseAsRupees,
  FULL_PERCENTAGE_BASIS_POINTS,
  parsePercentageToBasisPoints,
  parseRupeesToPaise,
  sumBigInts,
} from './money';

const UUID_PATTERN =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ISO_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;

export interface ParticipantFormRow {
  rowKey: string;
  userId: string;
  amount: string;
  percentage: string;
}

export interface ExpenseFormValues {
  groupId: string;
  description: string;
  totalAmount: string;
  splitType: SplitType;
  paidByUserId: string;
  expenseDate: string;
  participants: ParticipantFormRow[];
}

export interface ParticipantValidationError {
  userId?: string;
  amount?: string;
  percentage?: string;
}

export interface ExpenseFormErrors {
  groupId?: string;
  description?: string;
  totalAmount?: string;
  splitType?: string;
  paidByUserId?: string;
  expenseDate?: string;
  participants?: string;
  participantRows: Record<string, ParticipantValidationError>;
}

export function isValidUuid(value: string): boolean {
  return UUID_PATTERN.test(value.trim());
}

function isValidIsoDate(value: string): boolean {
  const trimmed = value.trim();
  if (!ISO_DATE_PATTERN.test(trimmed)) {
    return false;
  }
  const [y, m, d] = trimmed.split('-').map(Number);
  const dt = new Date(Date.UTC(y, m - 1, d));
  return (
    dt.getUTCFullYear() === y &&
    dt.getUTCMonth() === m - 1 &&
    dt.getUTCDate() === d
  );
}

export interface ExpenseValidationResult {
  isValid: boolean;
  errors: ExpenseFormErrors;
  requestPayload?: ExpenseRequest;
}

export function validateExpenseForm(values: ExpenseFormValues): ExpenseValidationResult {
  const errors: ExpenseFormErrors = {
    participantRows: {},
  };

  const groupId = values.groupId.trim();
  if (!groupId) {
    errors.groupId = 'Group ID is required.';
  } else if (!isValidUuid(groupId)) {
    errors.groupId = 'Group ID must be a valid UUID.';
  }

  const trimmedDescription = values.description.trim();
  if (!trimmedDescription) {
    errors.description = 'Description is required.';
  } else if (trimmedDescription.length > 255) {
    errors.description = 'Description must not exceed 255 characters.';
  }

  const totalPaise = parseRupeesToPaise(values.totalAmount);
  if (!values.totalAmount.trim()) {
    errors.totalAmount = 'Total amount is required.';
  } else if (totalPaise === null) {
    errors.totalAmount =
      'Enter a valid non-negative amount with at most 2 decimal places (up to 12 digits).';
  } else if (totalPaise < 1n) {
    errors.totalAmount = 'Total amount must be at least ₹0.01.';
  }

  const paidByUserId = values.paidByUserId.trim();
  if (!paidByUserId) {
    errors.paidByUserId = 'Paid by user ID is required.';
  } else if (!isValidUuid(paidByUserId)) {
    errors.paidByUserId = 'Paid by user ID must be a valid UUID.';
  }

  const expenseDate = values.expenseDate.trim();
  if (!expenseDate) {
    errors.expenseDate = 'Expense date is required.';
  } else if (!isValidIsoDate(expenseDate)) {
    errors.expenseDate = 'Expense date must be a valid date (YYYY-MM-DD).';
  }

  if (values.participants.length === 0) {
    errors.participants = 'At least one participant is required.';
  }

  const seenUserIds = new Set<string>();
  const parsedAmounts: bigint[] = [];
  const parsedPercentages: bigint[] = [];
  let hasRowErrors = false;

  for (const row of values.participants) {
    const rowError: ParticipantValidationError = {};
    const participantUserId = row.userId.trim();
    const normalizedUserKey = participantUserId.toLowerCase();

    if (!participantUserId) {
      rowError.userId = 'Participant user ID is required.';
    } else if (!isValidUuid(participantUserId)) {
      rowError.userId = 'Participant user ID must be a valid UUID.';
    } else if (seenUserIds.has(normalizedUserKey)) {
      rowError.userId = 'Duplicate participant user ID.';
    } else {
      seenUserIds.add(normalizedUserKey);
    }

    if (values.splitType === 'FIXED' || values.splitType === 'CUSTOM') {
      const amountPaise = parseRupeesToPaise(row.amount);
      if (!row.amount.trim()) {
        rowError.amount = 'Amount is required.';
      } else if (amountPaise === null) {
        rowError.amount =
          'Enter a valid non-negative amount with at most 2 decimal places.';
      } else {
        parsedAmounts.push(amountPaise);
      }
    } else if (values.splitType === 'PERCENTAGE') {
      const bps = parsePercentageToBasisPoints(row.percentage);
      if (!row.percentage.trim()) {
        rowError.percentage = 'Percentage is required.';
      } else if (bps === null) {
        rowError.percentage =
          'Enter a percentage between 0.00 and 100.00 with at most 2 decimal places.';
      } else {
        parsedPercentages.push(bps);
      }
    }

    if (rowError.userId || rowError.amount || rowError.percentage) {
      errors.participantRows[row.rowKey] = rowError;
      hasRowErrors = true;
    }
  }

  if (
    !errors.participants &&
    values.participants.length > 0 &&
    !hasRowErrors
  ) {
    if (
      (values.splitType === 'FIXED' || values.splitType === 'CUSTOM') &&
      totalPaise !== null &&
      totalPaise >= 1n
    ) {
      const allocatedPaise = sumBigInts(parsedAmounts);
      if (allocatedPaise !== totalPaise) {
        const diff = totalPaise - allocatedPaise;
        errors.participants =
          diff > 0n
            ? `Split amounts sum to ${formatPaiseAsRupees(allocatedPaise)}, which is ${formatPaiseAsRupees(diff)} less than total ${formatPaiseAsRupees(totalPaise)}.`
            : `Split amounts sum to ${formatPaiseAsRupees(allocatedPaise)}, which exceeds total ${formatPaiseAsRupees(totalPaise)} by ${formatPaiseAsRupees(-diff)}.`;
      }
    } else if (values.splitType === 'PERCENTAGE') {
      const allocatedBps = sumBigInts(parsedPercentages);
      if (allocatedBps !== FULL_PERCENTAGE_BASIS_POINTS) {
        const diff = FULL_PERCENTAGE_BASIS_POINTS - allocatedBps;
        errors.participants =
          diff > 0n
            ? `Split percentages sum to ${formatBasisPointsAsPercent(allocatedBps)}, remaining ${formatBasisPointsAsPercent(diff)} to reach 100.00%.`
            : `Split percentages sum to ${formatBasisPointsAsPercent(allocatedBps)}, exceeding 100.00% by ${formatBasisPointsAsPercent(-diff)}.`;
      }
    }
  }

  const isValid =
    !errors.groupId &&
    !errors.description &&
    !errors.totalAmount &&
    !errors.splitType &&
    !errors.paidByUserId &&
    !errors.expenseDate &&
    !errors.participants &&
    !hasRowErrors;

  if (!isValid || totalPaise === null) {
    return { isValid: false, errors };
  }

  const participants: ParticipantSplitRequest[] = values.participants.map(
    (row, index) => {
      const userId = row.userId.trim();
      if (values.splitType === 'FIXED' || values.splitType === 'CUSTOM') {
        return {
          userId,
          amount: formatMinorUnitsToDecimal(parsedAmounts[index]),
        };
      }
      if (values.splitType === 'PERCENTAGE') {
        return {
          userId,
          percentage: formatMinorUnitsToDecimal(parsedPercentages[index]),
        };
      }
      return { userId };
    },
  );

  return {
    isValid: true,
    errors,
    requestPayload: {
      groupId,
      description: trimmedDescription,
      totalAmount: formatMinorUnitsToDecimal(totalPaise),
      splitType: values.splitType,
      paidByUserId,
      expenseDate,
      participants,
    },
  };
}

export function formatApiErrorSummary(error: ApiClientError): string {
  if (error.details.length === 0) {
    return error.message;
  }
  const detailText = error.details
    .map((detail) => `${detail.field}: ${detail.message}`)
    .join('; ');
  return `${error.message} (${detailText})`;
}

export interface SettlementFormValues {
  groupId: string;
  fromUserId: string;
  toUserId: string;
  amount: string;
  note: string;
}

export interface SettlementFormErrors {
  groupId?: string;
  fromUserId?: string;
  toUserId?: string;
  amount?: string;
  note?: string;
}

export interface SettlementValidationResult {
  isValid: boolean;
  errors: SettlementFormErrors;
  requestPayload?: CreateSettlementRequest;
}

export function validateSettlementForm(
  values: SettlementFormValues,
  maxAllowedPaise?: bigint | null,
): SettlementValidationResult {
  const errors: SettlementFormErrors = {};

  const groupId = values.groupId.trim();
  if (!groupId) {
    errors.groupId = 'Group ID is required.';
  } else if (!isValidUuid(groupId)) {
    errors.groupId = 'Group ID must be a valid UUID.';
  }

  const fromUserId = values.fromUserId.trim();
  if (!fromUserId) {
    errors.fromUserId = 'Payer (debtor) user ID is required.';
  } else if (!isValidUuid(fromUserId)) {
    errors.fromUserId = 'Payer user ID must be a valid UUID.';
  }

  const toUserId = values.toUserId.trim();
  if (!toUserId) {
    errors.toUserId = 'Recipient (creditor) user ID is required.';
  } else if (!isValidUuid(toUserId)) {
    errors.toUserId = 'Recipient user ID must be a valid UUID.';
  } else if (fromUserId && fromUserId.toLowerCase() === toUserId.toLowerCase()) {
    errors.toUserId = 'Payer and recipient must be different users.';
  }

  const amountPaise = parseRupeesToPaise(values.amount);
  if (!values.amount.trim()) {
    errors.amount = 'Settlement amount is required.';
  } else if (amountPaise === null) {
    errors.amount =
      'Enter a valid amount with at most 2 decimal places (up to 12 digits).';
  } else if (amountPaise < 1n) {
    errors.amount = 'Settlement amount must be at least ₹0.01.';
  } else if (
    maxAllowedPaise !== undefined &&
    maxAllowedPaise !== null &&
    amountPaise > maxAllowedPaise
  ) {
    errors.amount = `Settlement amount cannot exceed outstanding debt (${formatPaiseAsRupees(maxAllowedPaise)}).`;
  }

  const trimmedNote = values.note.trim();
  if (trimmedNote.length > 255) {
    errors.note = 'Settlement note must not exceed 255 characters.';
  }

  const isValid =
    !errors.groupId &&
    !errors.fromUserId &&
    !errors.toUserId &&
    !errors.amount &&
    !errors.note;

  if (!isValid || amountPaise === null) {
    return { isValid: false, errors };
  }

  return {
    isValid: true,
    errors,
    requestPayload: {
      groupId,
      fromUserId,
      toUserId,
      amount: formatMinorUnitsToDecimal(amountPaise),
      note: trimmedNote || undefined,
    },
  };
}
