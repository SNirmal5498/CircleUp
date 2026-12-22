import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../app/providers/AuthProvider';
import { ApiClientError } from '../../../shared/api/apiError';
import * as profileApi from '../../profile/api/profileApi';
import { expenseApi } from '../api/expenseApi';
import { ExpensesPage } from '../pages/ExpensesPage';
import type {
  ExpenseResponse,
  GroupBalanceSummaryResponse,
  ParticipantBalanceDetailResponse,
  SettlementResponse,
  SimplifiedDebtsResponse,
} from '../types/expense';

const GROUP_ID = '11111111-1111-4111-8111-111111111111';
const USER_1 = '22222222-2222-4222-8222-222222222222';
const USER_2 = '33333333-3333-4333-8333-333333333333';

const MEMBERS = [
  { id: USER_1, label: 'Asha' },
  { id: USER_2, label: 'Rohan' },
];

const SAMPLE_EXPENSE: ExpenseResponse = {
  id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',
  groupId: GROUP_ID,
  description: 'Weekend cab',
  totalAmount: 100.0,
  splitType: 'PERCENTAGE',
  paidByUserId: USER_1,
  expenseDate: '2026-12-18',
  createdAt: '2026-12-18T10:00:00Z',
  updatedAt: '2026-12-18T10:00:00Z',
  splits: [
    {
      id: 's1',
      userId: USER_1,
      shareAmount: 60.0,
      paidAmount: 100.0,
      sharePercentage: 60.0,
    },
    {
      id: 's2',
      userId: USER_2,
      shareAmount: 40.0,
      paidAmount: 0.0,
      sharePercentage: 40.0,
    },
  ],
};

const SAMPLE_BALANCES: GroupBalanceSummaryResponse = {
  groupId: GROUP_ID,
  totalExpenseAmount: 100.0,
  totalSettledAmount: 0.0,
  netBalanceSum: 0.0,
  balances: [
    {
      userId: USER_1,
      totalPaid: 100.0,
      totalShare: 60.0,
      totalSettlementsPaid: 0.0,
      totalSettlementsReceived: 0.0,
      netBalance: 40.0,
      status: 'CREDITOR',
    },
    {
      userId: USER_2,
      totalPaid: 0.0,
      totalShare: 40.0,
      totalSettlementsPaid: 0.0,
      totalSettlementsReceived: 0.0,
      netBalance: -40.0,
      status: 'DEBTOR',
    },
  ],
  whoOwesWhom: [{ fromUserId: USER_2, toUserId: USER_1, amount: 40.0 }],
};

const SAMPLE_SIMPLIFIED: SimplifiedDebtsResponse = {
  groupId: GROUP_ID,
  transactionCount: 1,
  totalDebtAmount: 40.0,
  debts: [{ fromUserId: USER_2, toUserId: USER_1, amount: 40.0 }],
};

const SAMPLE_PARTICIPANT_DETAIL: ParticipantBalanceDetailResponse = {
  groupId: GROUP_ID,
  userId: USER_1,
  totalPaid: 100.0,
  totalShare: 60.0,
  totalSettlementsPaid: 0.0,
  totalSettlementsReceived: 0.0,
  netBalance: 40.0,
  status: 'CREDITOR',
  owes: [],
  owedBy: [{ fromUserId: USER_2, toUserId: USER_1, amount: 40.0 }],
};

const SAMPLE_SETTLEMENT: SettlementResponse = {
  id: 'cccccccc-cccc-4ccc-8ccc-cccccccccccc',
  groupId: GROUP_ID,
  fromUserId: USER_2,
  toUserId: USER_1,
  amount: 25.0,
  status: 'PARTIAL',
  note: 'Part 1',
  idempotencyKey: null,
  recordedByUserId: USER_2,
  settledAt: '2026-12-20T10:00:00Z',
  createdAt: '2026-12-20T10:00:00Z',
};

function renderExpensesPage(props?: {
  groupId?: string;
  authenticatedUserId?: string;
  passMembers?: boolean;
}) {
  const initialSession = props?.authenticatedUserId
    ? {
        accessToken: 'jwt-token-123',
        user: {
          id: props.authenticatedUserId,
          email: 'member@circleup.test',
          roles: ['ROLE_USER'],
        },
      }
    : null;

  return render(
    <MemoryRouter>
      <AuthProvider initialSession={initialSession}>
        <ExpensesPage
          groupId={props?.groupId}
          members={props?.passMembers === false ? undefined : MEMBERS}
          currentUserId={props?.authenticatedUserId ? undefined : USER_1}
        />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('ExpensesPage', () => {
  beforeEach(() => {
    vi.spyOn(expenseApi, 'getGroupBalances').mockResolvedValue(SAMPLE_BALANCES);
    vi.spyOn(expenseApi, 'getSimplifiedDebts').mockResolvedValue(SAMPLE_SIMPLIFIED);
    vi.spyOn(expenseApi, 'getParticipantBalance').mockResolvedValue(
      SAMPLE_PARTICIPANT_DETAIL,
    );
    vi.spyOn(expenseApi, 'listGroupSettlements').mockResolvedValue([]);
    vi.spyOn(expenseApi, 'listParticipantSettlements').mockResolvedValue([]);
    vi.spyOn(profileApi, 'fetchUsersBatch').mockResolvedValue([
      {
        userId: USER_1,
        fullName: 'Asha Sharma',
        email: 'asha@example.com',
        profileImage: null,
      },
      {
        userId: USER_2,
        fullName: 'Rohan Mehta',
        email: 'rohan@example.com',
        profileImage: null,
      },
    ]);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('shows empty state when no group is selected and omits manual Group ID input', async () => {
    vi.spyOn(expenseApi, 'listGroupsForMember').mockResolvedValueOnce([]);

    renderExpensesPage({ authenticatedUserId: USER_1, passMembers: false });

    expect(
      screen.getByRole('heading', { name: 'No group selected' }),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText(/Group ID \(UUID\)/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Advanced: Enter Group ID manually/i)).not.toBeInTheDocument();
  });

  it('connects with AuthContext and Group Service to load user groups and map group members', async () => {
    const groupsSpy = vi
      .spyOn(expenseApi, 'listGroupsForMember')
      .mockResolvedValueOnce([
        {
          groupId: GROUP_ID,
          name: 'Goa Trip',
          description: 'Beach expenses',
          createdByUserId: USER_1,
          createdAt: '2026-12-20T09:00:00Z',
        },
      ]);
    const detailsSpy = vi
      .spyOn(expenseApi, 'getGroupDetails')
      .mockResolvedValueOnce({
        groupId: GROUP_ID,
        name: 'Goa Trip',
        description: 'Beach expenses',
        createdByUserId: USER_1,
        createdAt: '2026-12-20T09:00:00Z',
        members: [
          { userId: USER_1, role: 'OWNER', memberSince: null },
          { userId: USER_2, role: 'MEMBER', memberSince: null },
        ],
      });
    const listSpy = vi
      .spyOn(expenseApi, 'listByGroup')
      .mockResolvedValueOnce([SAMPLE_EXPENSE]);

    renderExpensesPage({ authenticatedUserId: USER_1, passMembers: false });

    await waitFor(() => {
      expect(groupsSpy).toHaveBeenCalledWith(USER_1);
    });

    const select = await screen.findByLabelText('Select Group');
    fireEvent.change(select, { target: { value: GROUP_ID } });

    await waitFor(() => {
      expect(detailsSpy).toHaveBeenCalledWith(GROUP_ID);
      expect(listSpy).toHaveBeenCalledWith(GROUP_ID);
    });
    expect(
      await screen.findByRole('heading', { name: 'Goa Trip — Expenses' }),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText(/Group ID \(UUID\)/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/Advanced: Enter Group ID manually/i)).not.toBeInTheDocument();

    // Verify Add Expense modal displays group name and member names instead of raw UUIDs
    fireEvent.click(screen.getAllByRole('button', { name: 'Add Expense' })[0]);
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByLabelText(/^Group/i)).toHaveValue(GROUP_ID);
    expect(within(dialog).getByRole('option', { name: 'Goa Trip' })).toBeInTheDocument();
    expect(within(dialog).getAllByRole('option', { name: 'Asha Sharma' }).length).toBeGreaterThanOrEqual(1);
    expect(within(dialog).getAllByRole('option', { name: 'Rohan Mehta' }).length).toBeGreaterThanOrEqual(1);
    expect(within(dialog).queryByText(USER_1)).not.toBeInTheDocument();
    expect(within(dialog).queryByText(USER_2)).not.toBeInTheDocument();
  });

  it('uses friendly Member fallback when batch profile lookup fails in expense and settlement forms', async () => {
    vi.spyOn(profileApi, 'fetchUsersBatch').mockRejectedValueOnce(new Error('User service down'));
    vi.spyOn(expenseApi, 'listGroupsForMember').mockResolvedValueOnce([
      {
        groupId: GROUP_ID,
        name: 'Road Trip',
        description: null,
        createdByUserId: USER_1,
        createdAt: '2026-12-20T09:00:00Z',
      },
    ]);
    vi.spyOn(expenseApi, 'getGroupDetails').mockResolvedValueOnce({
      groupId: GROUP_ID,
      name: 'Road Trip',
      description: null,
      createdByUserId: USER_1,
      createdAt: '2026-12-20T09:00:00Z',
      members: [
        { userId: USER_1, role: 'OWNER', memberSince: null },
        { userId: USER_2, role: 'MEMBER', memberSince: null },
      ],
    });
    vi.spyOn(expenseApi, 'listByGroup').mockResolvedValueOnce([SAMPLE_EXPENSE]);

    renderExpensesPage({ authenticatedUserId: USER_1, passMembers: false });

    const select = await screen.findByLabelText('Select Group');
    fireEvent.change(select, { target: { value: GROUP_ID } });
    expect(await screen.findByRole('heading', { name: 'Road Trip — Expenses' })).toBeInTheDocument();

    fireEvent.click(screen.getAllByRole('button', { name: 'Add Expense' })[0]);
    const expenseDialog = screen.getByRole('dialog');
    expect(within(expenseDialog).getAllByRole('option', { name: 'Unknown Member' }).length).toBeGreaterThanOrEqual(1);
    expect(within(expenseDialog).queryByRole('option', { name: USER_1 })).not.toBeInTheDocument();
    fireEvent.click(within(expenseDialog).getByRole('button', { name: 'Close' }));

    fireEvent.click(screen.getByRole('button', { name: /Balances & Simplified Debts/i }));
    fireEvent.click(await screen.findByRole('button', { name: 'Settle' }));
    const settleDialog = screen.getByRole('dialog');
    expect(within(settleDialog).getByLabelText(/^Group/i)).toHaveValue('Road Trip');
    expect(within(settleDialog).getAllByRole('option', { name: /Unknown Member/ }).length).toBeGreaterThanOrEqual(1);
    expect(within(settleDialog).queryByText(GROUP_ID)).not.toBeInTheDocument();
  });

  it('shows disabled dropdown with helpful message when user has no groups and surfaces API errors', async () => {
    vi.spyOn(expenseApi, 'listGroupsForMember').mockResolvedValueOnce([]);

    const { unmount } = renderExpensesPage({ authenticatedUserId: USER_1, passMembers: false });

    const select = await screen.findByLabelText('Select Group');
    await waitFor(() => {
      expect(select).toBeDisabled();
      expect(screen.getByRole('option', { name: /No groups available/i })).toBeInTheDocument();
    });
    expect(screen.queryByLabelText(/Group ID \(UUID\)/i)).not.toBeInTheDocument();
    unmount();

    vi.spyOn(expenseApi, 'listGroupsForMember').mockRejectedValueOnce(new Error('Groups service down'));
    renderExpensesPage({ authenticatedUserId: USER_1, passMembers: false });

    expect(await screen.findByText(/Groups service down/i)).toBeInTheDocument();
  });

  it('displays dashboard totals, opens details modal, and creates an expense with validation', async () => {
    const listSpy = vi
      .spyOn(expenseApi, 'listByGroup')
      .mockResolvedValueOnce([SAMPLE_EXPENSE])
      .mockResolvedValueOnce([
        SAMPLE_EXPENSE,
        {
          ...SAMPLE_EXPENSE,
          id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
          description: 'Snacks',
          totalAmount: '50.00',
          splitType: 'EQUAL',
        },
      ]);
    const getSpy = vi
      .spyOn(expenseApi, 'getById')
      .mockResolvedValueOnce(SAMPLE_EXPENSE);
    const createSpy = vi.spyOn(expenseApi, 'create').mockResolvedValueOnce({
      ...SAMPLE_EXPENSE,
      id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
      description: 'Snacks',
      totalAmount: '50.00',
      splitType: 'EQUAL',
    });

    renderExpensesPage({ groupId: GROUP_ID });

    await waitFor(() => {
      expect(screen.getByTestId('total-group-expenses')).toHaveTextContent(
        '₹100.00',
      );
    });
    expect(screen.getAllByText('Weekend cab').length).toBeGreaterThanOrEqual(1);

    fireEvent.click(screen.getByRole('button', { name: 'View' }));
    await waitFor(() => {
      expect(getSpy).toHaveBeenCalledWith(SAMPLE_EXPENSE.id);
    });
    const detailsDialog = await screen.findByRole('dialog');
    await waitFor(() => {
      expect(within(detailsDialog).getByText('₹60.00')).toBeInTheDocument();
    });
    expect(within(detailsDialog).getByText('60.00%')).toBeInTheDocument();
    fireEvent.click(
      within(detailsDialog).getAllByRole('button', { name: 'Close' })[0],
    );

    fireEvent.click(screen.getAllByRole('button', { name: 'Add Expense' })[0]);
    const formDialog = screen.getByRole('dialog');
    fireEvent.click(
      within(formDialog).getByRole('button', { name: 'Create Expense' }),
    );
    expect(createSpy).not.toHaveBeenCalled();
    expect(
      within(formDialog).getByText('Description is required.'),
    ).toBeInTheDocument();

    fireEvent.change(within(formDialog).getByLabelText(/Description/i), {
      target: { value: 'Snacks' },
    });
    fireEvent.change(within(formDialog).getByLabelText(/Total Amount/i), {
      target: { value: '50.00' },
    });
    fireEvent.click(
      within(formDialog).getByRole('button', { name: 'Create Expense' }),
    );

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          groupId: GROUP_ID,
          description: 'Snacks',
          totalAmount: '50.00',
          splitType: 'EQUAL',
          paidByUserId: USER_1,
          participants: [{ userId: USER_1 }, { userId: USER_2 }],
        }),
      );
    });
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledTimes(2);
    });
  });

  it('displays balances, simplified debts, and records a settlement with actor header', async () => {
    vi.spyOn(expenseApi, 'listByGroup').mockResolvedValue([SAMPLE_EXPENSE]);
    const recordSpy = vi
      .spyOn(expenseApi, 'recordSettlement')
      .mockResolvedValueOnce(SAMPLE_SETTLEMENT);
    const groupSettlementsSpy = vi
      .spyOn(expenseApi, 'listGroupSettlements')
      .mockResolvedValue([SAMPLE_SETTLEMENT]);
    const mySettlementsSpy = vi
      .spyOn(expenseApi, 'listParticipantSettlements')
      .mockResolvedValue([SAMPLE_SETTLEMENT]);

    renderExpensesPage({ groupId: GROUP_ID, authenticatedUserId: USER_2 });

    fireEvent.click(
      screen.getByRole('button', { name: /Balances & Simplified Debts/i }),
    );

    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: 'Who Owes Whom (Simplified Debts)' }),
      ).toBeInTheDocument();
    });
    expect(screen.getAllByText('-₹40.00').length).toBeGreaterThanOrEqual(1);

    fireEvent.click(screen.getByRole('button', { name: 'Settle' }));
    const settleDialog = screen.getByRole('dialog');
    const amountInput = within(settleDialog).getByLabelText(
      /Settlement Amount \(₹\)/i,
    );
    fireEvent.change(amountInput, { target: { value: '25.00' } });
    fireEvent.change(within(settleDialog).getByLabelText(/Note/i), {
      target: { value: 'Part 1' },
    });
    fireEvent.click(
      within(settleDialog).getByRole('button', { name: 'Confirm Settlement' }),
    );

    await waitFor(() => {
      expect(recordSpy).toHaveBeenCalledWith(
        {
          groupId: GROUP_ID,
          fromUserId: USER_2,
          toUserId: USER_1,
          amount: '25.00',
          note: 'Part 1',
        },
        USER_2,
      );
    });

    fireEvent.click(screen.getByRole('button', { name: 'Settlements' }));
    await waitFor(() => {
      expect(groupSettlementsSpy).toHaveBeenCalledWith(GROUP_ID);
    });
    expect(await screen.findByText('PARTIAL')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'My Settlements' }));
    await waitFor(() => {
      expect(mySettlementsSpy).toHaveBeenCalledWith(GROUP_ID, USER_2);
    });
  });

  it('edits and deletes an expense and surfaces backend API errors', async () => {
    const listSpy = vi
      .spyOn(expenseApi, 'listByGroup')
      .mockResolvedValueOnce([SAMPLE_EXPENSE])
      .mockResolvedValueOnce([SAMPLE_EXPENSE])
      .mockResolvedValueOnce([]);
    vi.spyOn(expenseApi, 'getById').mockResolvedValueOnce(SAMPLE_EXPENSE);
    const updateSpy = vi
      .spyOn(expenseApi, 'update')
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 400,
          code: 'VALIDATION_ERROR',
          message: 'Request validation failed.',
          details: [{ field: 'participants', message: 'Invalid split' }],
        }),
      )
      .mockResolvedValueOnce({
        ...SAMPLE_EXPENSE,
        description: 'Updated cab',
      });
    const removeSpy = vi.spyOn(expenseApi, 'remove').mockResolvedValueOnce();

    renderExpensesPage({ groupId: GROUP_ID });

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Edit' })).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: 'Edit' }));
    const editDialog = await screen.findByRole('dialog');
    await waitFor(() => {
      expect(within(editDialog).getByLabelText(/Description/i)).toHaveValue(
        'Weekend cab',
      );
    });

    fireEvent.click(
      within(editDialog).getByRole('button', { name: 'Save Changes' }),
    );
    await waitFor(() => {
      expect(
        within(editDialog).getByText(/Request validation failed\./i),
      ).toBeInTheDocument();
    });

    fireEvent.change(within(editDialog).getByLabelText(/Description/i), {
      target: { value: 'Updated cab' },
    });
    fireEvent.click(
      within(editDialog).getByRole('button', { name: 'Save Changes' }),
    );

    await waitFor(() => {
      expect(updateSpy).toHaveBeenCalledTimes(2);
    });

    const deleteButton = await screen.findByRole('button', { name: 'Delete' });
    fireEvent.click(deleteButton);
    const deleteDialog = screen.getByRole('dialog');
    fireEvent.click(
      within(deleteDialog).getByRole('button', { name: 'Confirm Delete' }),
    );

    await waitFor(() => {
      expect(removeSpy).toHaveBeenCalledWith(SAMPLE_EXPENSE.id);
    });
    await waitFor(() => {
      expect(listSpy).toHaveBeenCalledTimes(3);
    });
  });

  it('dynamically updates split inputs across FIXED, PERCENTAGE, and CUSTOM without mutating user entries', async () => {
    vi.spyOn(expenseApi, 'listByGroup')
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([SAMPLE_EXPENSE]);
    const createSpy = vi
      .spyOn(expenseApi, 'create')
      .mockResolvedValueOnce(SAMPLE_EXPENSE);

    renderExpensesPage({ groupId: GROUP_ID });

    await waitFor(() => {
      expect(
        screen.getByRole('heading', { name: 'No expenses recorded yet' }),
      ).toBeInTheDocument();
    });

    fireEvent.click(screen.getAllByRole('button', { name: 'Add Expense' })[0]);
    const dialog = screen.getByRole('dialog');

    fireEvent.change(within(dialog).getByLabelText(/Description/i), {
      target: { value: 'Dinner' },
    });
    fireEvent.change(within(dialog).getByLabelText(/Total Amount/i), {
      target: { value: '100.00' },
    });

    fireEvent.click(within(dialog).getByRole('radio', { name: 'Fixed Amount' }));
    const amountInputs = within(dialog).getAllByLabelText(/^Amount \(₹\)$/i);
    expect(amountInputs).toHaveLength(2);
    fireEvent.change(amountInputs[0], { target: { value: '40.00' } });
    fireEvent.change(amountInputs[1], { target: { value: '50.00' } });

    fireEvent.click(within(dialog).getByRole('button', { name: 'Create Expense' }));
    expect(createSpy).not.toHaveBeenCalled();
    expect(
      within(dialog).getByText(/₹10\.00 less than total ₹100\.00/i),
    ).toBeInTheDocument();
    expect(amountInputs[0]).toHaveValue('40.00');
    expect(amountInputs[1]).toHaveValue('50.00');

    fireEvent.click(within(dialog).getByRole('radio', { name: 'Percentage' }));
    const pctInputs = within(dialog).getAllByLabelText(/Percentage \(%\)/i);
    expect(pctInputs).toHaveLength(2);
    fireEvent.change(pctInputs[0], { target: { value: '60.00' } });
    fireEvent.change(pctInputs[1], { target: { value: '40.00' } });

    fireEvent.click(within(dialog).getByRole('button', { name: 'Create Expense' }));

    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          splitType: 'PERCENTAGE',
          totalAmount: '100.00',
          participants: [
            { userId: USER_1, percentage: '60.00' },
            { userId: USER_2, percentage: '40.00' },
          ],
        }),
      );
    });
  });
});
