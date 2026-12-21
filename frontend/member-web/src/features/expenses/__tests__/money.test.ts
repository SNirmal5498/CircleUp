import { describe, expect, it } from 'vitest';
import {
  computeEqualSplitPreview,
  formatApiAmountAsRupees,
  formatMinorUnitsToDecimal,
  formatPaiseAsRupees,
  parsePercentageToBasisPoints,
  parseRupeesToPaise,
  sumBigInts,
} from '../utils/money';
import {
  validateExpenseForm,
  validateSettlementForm,
  type ExpenseFormValues,
} from '../utils/validation';

const GROUP_ID = '11111111-1111-4111-8111-111111111111';
const USER_1 = '22222222-2222-4222-8222-222222222222';
const USER_2 = '33333333-3333-4333-8333-333333333333';
const USER_3 = '44444444-4444-4444-8444-444444444444';

describe('money BigInt utilities', () => {
  it('parses and formats rupees in exact paise without floating-point drift', () => {
    const a = parseRupeesToPaise('0.1');
    const b = parseRupeesToPaise('0.2');
    expect(a).toBe(10n);
    expect(b).toBe(20n);
    expect(sumBigInts([a!, b!])).toBe(30n);
    expect(formatMinorUnitsToDecimal(sumBigInts([a!, b!]))).toBe('0.30');

    expect(parseRupeesToPaise('10.005')).toBeNull();
    expect(parseRupeesToPaise('-1.00')).toBeNull();
    expect(parseRupeesToPaise('abc')).toBeNull();
    expect(formatPaiseAsRupees(123456789n)).toBe('₹12,34,567.89');
  });

  it('computes exact equal split previews matching MoneyPolicy remainder distribution', () => {
    const shares = computeEqualSplitPreview(10_000n, 3);
    expect(shares).toEqual([3334n, 3333n, 3333n]);
    expect(sumBigInts(shares)).toBe(10_000n);
  });

  it('parses percentages into basis points up to 100.00%', () => {
    expect(parsePercentageToBasisPoints('33.33')).toBe(3333n);
    expect(parsePercentageToBasisPoints('100')).toBe(10_000n);
    expect(parsePercentageToBasisPoints('100.01')).toBeNull();
    expect(parsePercentageToBasisPoints('33.333')).toBeNull();
  });
});

describe('validateExpenseForm', () => {
  function baseForm(overrides: Partial<ExpenseFormValues> = {}): ExpenseFormValues {
    return {
      groupId: GROUP_ID,
      description: 'Team lunch',
      totalAmount: '100.00',
      splitType: 'EQUAL',
      paidByUserId: USER_1,
      expenseDate: '2026-12-19',
      participants: [
        { rowKey: 'r1', userId: USER_1, amount: '', percentage: '' },
        { rowKey: 'r2', userId: USER_2, amount: '', percentage: '' },
      ],
      ...overrides,
    };
  }

  it('accepts valid FIXED and PERCENTAGE split allocations', () => {
    const fixedResult = validateExpenseForm(
      baseForm({
        splitType: 'FIXED',
        totalAmount: '120.50',
        participants: [
          { rowKey: 'r1', userId: USER_1, amount: '70.25', percentage: '' },
          { rowKey: 'r2', userId: USER_2, amount: '50.25', percentage: '' },
        ],
      }),
    );
    expect(fixedResult.isValid).toBe(true);
    expect(fixedResult.requestPayload?.totalAmount).toBe('120.50');
    expect(fixedResult.requestPayload?.participants).toEqual([
      { userId: USER_1, amount: '70.25' },
      { userId: USER_2, amount: '50.25' },
    ]);

    const pctResult = validateExpenseForm(
      baseForm({
        splitType: 'PERCENTAGE',
        totalAmount: '10.00',
        participants: [
          { rowKey: 'r1', userId: USER_1, amount: '', percentage: '33.33' },
          { rowKey: 'r2', userId: USER_2, amount: '', percentage: '33.33' },
          { rowKey: 'r3', userId: USER_3, amount: '', percentage: '33.34' },
        ],
      }),
    );
    expect(pctResult.isValid).toBe(true);
    expect(pctResult.requestPayload?.participants).toEqual([
      { userId: USER_1, percentage: '33.33' },
      { userId: USER_2, percentage: '33.33' },
      { userId: USER_3, percentage: '33.34' },
    ]);
  });

  it('rejects duplicate participants, mismatched fixed sums, and mismatched percentages', () => {
    const dupResult = validateExpenseForm(
      baseForm({
        participants: [
          { rowKey: 'r1', userId: USER_1, amount: '', percentage: '' },
          { rowKey: 'r2', userId: USER_1.toUpperCase(), amount: '', percentage: '' },
        ],
      }),
    );
    expect(dupResult.isValid).toBe(false);
    expect(dupResult.errors.participantRows.r2?.userId).toContain('Duplicate');

    const badSumResult = validateExpenseForm(
      baseForm({
        splitType: 'CUSTOM',
        totalAmount: '100.00',
        participants: [
          { rowKey: 'r1', userId: USER_1, amount: '60.00', percentage: '' },
          { rowKey: 'r2', userId: USER_2, amount: '30.00', percentage: '' },
        ],
      }),
    );
    expect(badSumResult.isValid).toBe(false);
    expect(badSumResult.errors.participants).toContain('₹10.00 less');

    const badPctResult = validateExpenseForm(
      baseForm({
        splitType: 'PERCENTAGE',
        participants: [
          { rowKey: 'r1', userId: USER_1, amount: '', percentage: '60.00' },
          { rowKey: 'r2', userId: USER_2, amount: '', percentage: '50.00' },
        ],
      }),
    );
    expect(badPctResult.isValid).toBe(false);
    expect(badPctResult.errors.participants).toContain('exceeding 100.00% by 10.00%');
  });
});

describe('validateSettlementForm & signed currency formatting', () => {
  it('formats negative and positive API rupee amounts accurately', () => {
    expect(formatApiAmountAsRupees(-33.33)).toBe('-₹33.33');
    expect(formatApiAmountAsRupees('1250.5')).toBe('₹1,250.50');
  });

  it('validates partial settlement and rejects overpayment or same-user transfers', () => {
    const valid = validateSettlementForm(
      {
        groupId: GROUP_ID,
        fromUserId: USER_2,
        toUserId: USER_1,
        amount: '30.00',
        note: 'Partial UPI',
      },
      5000n,
    );
    expect(valid.isValid).toBe(true);
    expect(valid.requestPayload).toEqual({
      groupId: GROUP_ID,
      fromUserId: USER_2,
      toUserId: USER_1,
      amount: '30.00',
      note: 'Partial UPI',
    });

    const overpay = validateSettlementForm(
      {
        groupId: GROUP_ID,
        fromUserId: USER_2,
        toUserId: USER_1,
        amount: '50.01',
        note: '',
      },
      5000n,
    );
    expect(overpay.isValid).toBe(false);
    expect(overpay.errors.amount).toContain('₹50.00');

    const sameUser = validateSettlementForm({
      groupId: GROUP_ID,
      fromUserId: USER_1,
      toUserId: USER_1,
      amount: '10.00',
      note: '',
    });
    expect(sameUser.isValid).toBe(false);
    expect(sameUser.errors.toUserId).toContain('different');
  });
});
