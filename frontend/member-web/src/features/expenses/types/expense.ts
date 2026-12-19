export type SplitType = 'EQUAL' | 'FIXED' | 'PERCENTAGE' | 'CUSTOM';

export const SPLIT_TYPES: readonly SplitType[] = [
  'EQUAL',
  'FIXED',
  'PERCENTAGE',
  'CUSTOM',
] as const;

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

export interface ExpenseMemberOption {
  id: string;
  label?: string;
  email?: string;
}
