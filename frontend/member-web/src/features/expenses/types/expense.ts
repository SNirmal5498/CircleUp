export type SplitType = 'EQUAL' | 'FIXED' | 'PERCENTAGE' | 'CUSTOM';

export const SPLIT_TYPES: readonly SplitType[] = [
  'EQUAL',
  'FIXED',
  'PERCENTAGE',
  'CUSTOM',
] as const;

export type BalanceStatus = 'CREDITOR' | 'DEBTOR' | 'SETTLED';

export type SettlementStatus = 'PARTIAL' | 'COMPLETED';

export interface ParticipantSplitRequest {
  userId: string;
  amount?: string;
  percentage?: string;
}

export interface ExpenseRequest {
  groupId: string;
  description: string;
  totalAmount: string;
  splitType: SplitType;
  paidByUserId: string;
  expenseDate: string;
  participants: ParticipantSplitRequest[];
}

export interface ExpenseSplitResponse {
  id: string;
  userId: string;
  shareAmount: number | string;
  paidAmount: number | string;
  sharePercentage: number | string | null;
}

export interface ExpenseResponse {
  id: string;
  groupId: string;
  description: string;
  totalAmount: number | string;
  splitType: SplitType;
  paidByUserId: string;
  expenseDate: string;
  createdAt: string;
  updatedAt: string;
  splits: ExpenseSplitResponse[];
}

export interface DebtTransferResponse {
  fromUserId: string;
  toUserId: string;
  amount: number | string;
}

export interface ParticipantBalanceResponse {
  userId: string;
  totalPaid: number | string;
  totalShare: number | string;
  totalSettlementsPaid: number | string;
  totalSettlementsReceived: number | string;
  netBalance: number | string;
  status: BalanceStatus;
}

export interface GroupBalanceSummaryResponse {
  groupId: string;
  totalExpenseAmount: number | string;
  totalSettledAmount: number | string;
  netBalanceSum: number | string;
  balances: ParticipantBalanceResponse[];
  whoOwesWhom: DebtTransferResponse[];
}

export interface ParticipantBalanceDetailResponse {
  groupId: string;
  userId: string;
  totalPaid: number | string;
  totalShare: number | string;
  totalSettlementsPaid: number | string;
  totalSettlementsReceived: number | string;
  netBalance: number | string;
  status: BalanceStatus;
  owes: DebtTransferResponse[];
  owedBy: DebtTransferResponse[];
}

export interface SimplifiedDebtsResponse {
  groupId: string;
  transactionCount: number;
  totalDebtAmount: number | string;
  debts: DebtTransferResponse[];
}

export interface CreateSettlementRequest {
  groupId: string;
  fromUserId: string;
  toUserId: string;
  amount: string;
  note?: string;
  idempotencyKey?: string;
}

export interface SettlementResponse {
  id: string;
  groupId: string;
  fromUserId: string;
  toUserId: string;
  amount: number | string;
  status: SettlementStatus;
  note: string | null;
  idempotencyKey: string | null;
  recordedByUserId: string | null;
  settledAt: string;
  createdAt: string;
}

export interface ExpenseMemberOption {
  id: string;
  label?: string;
  email?: string;
}

/**
 * Mirrors Group Service GroupSummaryDTO for read-only group selection.
 */
export interface GroupSummaryOption {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
}

/**
 * Mirrors Group Service GroupMemberDTO inside GroupResponseDTO.
 */
export interface GroupMemberRecord {
  userId: string;
  role: string;
  memberSince: string | null;
}

/**
 * Mirrors Group Service GroupResponseDTO for reading group members.
 */
export interface GroupDetailsRecord {
  groupId: string;
  name: string;
  description: string | null;
  createdByUserId: string;
  createdAt: string | null;
  members: GroupMemberRecord[];
}
