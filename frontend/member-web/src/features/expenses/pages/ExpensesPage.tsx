import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../../app/providers/authContext';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { expenseApi, mapGroupMembersToExpenseOptions } from '../api/expenseApi';
import { DeleteExpenseDialog } from '../components/DeleteExpenseDialog';
import { ExpenseDetailsModal } from '../components/ExpenseDetailsModal';
import { ExpenseFormModal } from '../components/ExpenseFormModal';
import { ExpenseList } from '../components/ExpenseList';
import { ExpenseSummaryBar } from '../components/ExpenseSummaryBar';
import { GroupBalancesPanel } from '../components/GroupBalancesPanel';
import { RecordSettlementModal } from '../components/RecordSettlementModal';
import { SettlementsPanel } from '../components/SettlementsPanel';
import type {
  CreateSettlementRequest,
  DebtTransferResponse,
  ExpenseMemberOption,
  ExpenseRequest,
  ExpenseResponse,
  GroupBalanceSummaryResponse,
  GroupDetailsRecord,
  GroupSummaryOption,
  ParticipantBalanceDetailResponse,
  SettlementResponse,
  SimplifiedDebtsResponse,
} from '../types/expense';
import { formatApiErrorSummary, isValidUuid } from '../utils/validation';
import '../styles/expenses.css';

type ExpenseWorkspaceTab = 'expenses' | 'balances' | 'settlements';

export interface ExpensesPageProps {
  /** Optional group ID supplied by parent Group feature/route integration. */
  groupId?: string;
  /** Optional group members supplied by parent Group/User context. */
  members?: readonly ExpenseMemberOption[];
  /** Optional current user ID override; defaults to authenticated user ID when signed in. */
  currentUserId?: string;
}

export function ExpensesPage({
  groupId: propGroupId,
  members: propMembers,
  currentUserId: propCurrentUserId,
}: ExpensesPageProps) {
  const { groupId: paramGroupId } = useParams<{ groupId?: string }>();
  const [searchParams] = useSearchParams();
  const { user } = useAuth();

  const resolvedContextGroupId =
    (propGroupId ?? paramGroupId ?? searchParams.get('groupId') ?? '').trim();
  const effectiveCurrentUserId = (propCurrentUserId ?? user?.id ?? '').trim() || undefined;

  const [activeTab, setActiveTab] = useState<ExpenseWorkspaceTab>('expenses');
  const [groupInput, setGroupInput] = useState(resolvedContextGroupId);
  const [submittedGroupId, setSubmittedGroupId] = useState('');
  const [groupInputError, setGroupInputError] = useState<string | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);

  // Read-only Group Service integration state (never invents groups or IDs)
  const [groupsState, setGroupsState] = useState<{
    memberUserId: string;
    items: GroupSummaryOption[];
    error: string | null;
  }>({
    memberUserId: '',
    items: [],
    error: null,
  });

  const [groupDetailsState, setGroupDetailsState] = useState<{
    groupId: string;
    details: GroupDetailsRecord | null;
  }>({
    groupId: '',
    details: null,
  });

  const activeGroupId = isValidUuid(resolvedContextGroupId)
    ? resolvedContextGroupId
    : submittedGroupId;
  const activeLoadKey = activeGroupId ? `${activeGroupId}#${reloadNonce}` : '';

  const [loadState, setLoadState] = useState<{
    loadKey: string;
    groupId: string;
    items: ExpenseResponse[];
    error: string | null;
  }>({
    loadKey: '',
    groupId: '',
    items: [],
    error: null,
  });

  const [balancesState, setBalancesState] = useState<{
    loadKey: string;
    groupId: string;
    summary: GroupBalanceSummaryResponse | null;
    simplified: SimplifiedDebtsResponse | null;
    error: string | null;
  }>({
    loadKey: '',
    groupId: '',
    summary: null,
    simplified: null,
    error: null,
  });

  const [selectedParticipantId, setSelectedParticipantId] = useState<string>('');
  const effectiveSelectedParticipantId =
    selectedParticipantId || effectiveCurrentUserId || '';

  const [participantDetailState, setParticipantDetailState] = useState<{
    key: string;
    detail: ParticipantBalanceDetailResponse | null;
    error: string | null;
  }>({
    key: '',
    detail: null,
    error: null,
  });

  const [filterSettlementsByMe, setFilterSettlementsByMe] = useState(false);
  const settlementFilterUserId =
    filterSettlementsByMe && effectiveCurrentUserId ? effectiveCurrentUserId : '';
  const activeSettlementLoadKey = activeGroupId
    ? `${activeGroupId}#${settlementFilterUserId}#${reloadNonce}`
    : '';

  const [settlementsState, setSettlementsState] = useState<{
    loadKey: string;
    groupId: string;
    items: SettlementResponse[];
    error: string | null;
  }>({
    loadKey: '',
    groupId: '',
    items: [],
    error: null,
  });

  const [feedbackNotice, setFeedbackNotice] = useState<string | null>(null);

  const [formOpen, setFormOpen] = useState(false);
  const [formMode, setFormMode] = useState<'create' | 'edit'>('create');
  const [editingExpenseId, setEditingExpenseId] = useState<string | null>(null);
  const [editingExpense, setEditingExpense] = useState<ExpenseResponse | null>(null);
  const [isLoadingEdit, setIsLoadingEdit] = useState(false);
  const [editLoadError, setEditLoadError] = useState<string | null>(null);
  const [isSubmittingForm, setIsSubmittingForm] = useState(false);
  const [formSubmitError, setFormSubmitError] = useState<string | null>(null);

  const [detailsOpen, setDetailsOpen] = useState(false);
  const [detailsExpense, setDetailsExpense] = useState<ExpenseResponse | null>(null);
  const [isLoadingDetails, setIsLoadingDetails] = useState(false);
  const [detailsError, setDetailsError] = useState<string | null>(null);

  const [deletingExpense, setDeletingExpense] = useState<ExpenseResponse | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const [settlementModalOpen, setSettlementModalOpen] = useState(false);
  const [settlementInitialTransfer, setSettlementInitialTransfer] =
    useState<DebtTransferResponse | null>(null);
  const [isSubmittingSettlement, setIsSubmittingSettlement] = useState(false);
  const [settlementSubmitError, setSettlementSubmitError] = useState<string | null>(null);

  // Load signed-in user's groups from Group Service when no groupId is forced by route/props.
  useEffect(() => {
    if (!effectiveCurrentUserId || resolvedContextGroupId) {
      return;
    }
    let cancelled = false;
    const targetMemberId = effectiveCurrentUserId;

    expenseApi
      .listGroupsForMember(targetMemberId)
      .then((groups) => {
        if (!cancelled) {
          setGroupsState({
            memberUserId: targetMemberId,
            items: groups,
            error: null,
          });
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const apiError = normalizeApiError(err);
          setGroupsState({
            memberUserId: targetMemberId,
            items: [],
            error: formatApiErrorSummary(apiError),
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [effectiveCurrentUserId, resolvedContextGroupId]);

  // Fetch group details & members from Group Service when members aren't supplied by props.
  useEffect(() => {
    if (propMembers !== undefined || !activeGroupId || !isValidUuid(activeGroupId) || !effectiveCurrentUserId) {
      return;
    }
    let cancelled = false;
    const targetGroupId = activeGroupId;

    expenseApi
      .getGroupDetails(targetGroupId)
      .then((groupDetails) => {
        if (!cancelled) {
          setGroupDetailsState({
            groupId: targetGroupId,
            details: groupDetails,
          });
        }
      })
      .catch(() => {
        if (!cancelled) {
          setGroupDetailsState({
            groupId: targetGroupId,
            details: null,
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [propMembers, activeGroupId, effectiveCurrentUserId]);

  // Fetch expenses for active group.
  useEffect(() => {
    if (!activeGroupId || !isValidUuid(activeGroupId)) {
      return;
    }

    let cancelled = false;
    const targetGroupId = activeGroupId;
    const targetLoadKey = activeLoadKey;

    expenseApi
      .listByGroup(targetGroupId)
      .then((data) => {
        if (!cancelled) {
          setLoadState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            items: data,
            error: null,
          });
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const apiError = normalizeApiError(err);
          setLoadState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            items: [],
            error: formatApiErrorSummary(apiError),
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [activeGroupId, activeLoadKey]);

  // Fetch group balances & simplified debts whenever activeGroupId or reloadNonce changes.
  useEffect(() => {
    if (!activeGroupId || !isValidUuid(activeGroupId)) {
      return;
    }

    let cancelled = false;
    const targetGroupId = activeGroupId;
    const targetLoadKey = activeLoadKey;

    Promise.all([
      expenseApi.getGroupBalances(targetGroupId),
      expenseApi.getSimplifiedDebts(targetGroupId),
    ])
      .then(([summary, simplified]) => {
        if (!cancelled) {
          setBalancesState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            summary,
            simplified,
            error: null,
          });
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const apiError = normalizeApiError(err);
          setBalancesState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            summary: null,
            simplified: null,
            error: formatApiErrorSummary(apiError),
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [activeGroupId, activeLoadKey]);

  // Fetch individual participant balance when Balances tab is active and a participant is selected.
  const participantDetailKey =
    activeGroupId && isValidUuid(effectiveSelectedParticipantId)
      ? `${activeGroupId}#${effectiveSelectedParticipantId}#${reloadNonce}`
      : '';

  useEffect(() => {
    if (
      activeTab !== 'balances' ||
      !activeGroupId ||
      !isValidUuid(activeGroupId) ||
      !isValidUuid(effectiveSelectedParticipantId)
    ) {
      return;
    }

    let cancelled = false;
    const targetGroupId = activeGroupId;
    const targetUserId = effectiveSelectedParticipantId;
    const targetKey = participantDetailKey;

    expenseApi
      .getParticipantBalance(targetGroupId, targetUserId)
      .then((detail) => {
        if (!cancelled) {
          setParticipantDetailState({
            key: targetKey,
            detail,
            error: null,
          });
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const apiError = normalizeApiError(err);
          setParticipantDetailState({
            key: targetKey,
            detail: null,
            error: formatApiErrorSummary(apiError),
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [
    activeTab,
    activeGroupId,
    effectiveSelectedParticipantId,
    participantDetailKey,
  ]);

  // Fetch group or participant settlement history when Settlements tab is active.
  useEffect(() => {
    if (
      activeTab !== 'settlements' ||
      !activeGroupId ||
      !isValidUuid(activeGroupId)
    ) {
      return;
    }

    let cancelled = false;
    const targetGroupId = activeGroupId;
    const targetUserId = settlementFilterUserId;
    const targetLoadKey = activeSettlementLoadKey;

    const request = targetUserId
      ? expenseApi.listParticipantSettlements(targetGroupId, targetUserId)
      : expenseApi.listGroupSettlements(targetGroupId);

    request
      .then((items) => {
        if (!cancelled) {
          setSettlementsState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            items,
            error: null,
          });
        }
      })
      .catch((err) => {
        if (!cancelled) {
          const apiError = normalizeApiError(err);
          setSettlementsState({
            loadKey: targetLoadKey,
            groupId: targetGroupId,
            items: [],
            error: formatApiErrorSummary(apiError),
          });
        }
      });

    return () => {
      cancelled = true;
    };
  }, [activeTab, activeGroupId, settlementFilterUserId, activeSettlementLoadKey]);

  const resolvedGroupDetails =
    groupDetailsState.groupId === activeGroupId ? groupDetailsState.details : null;

  const effectiveMembers: readonly ExpenseMemberOption[] | undefined =
    propMembers !== undefined
      ? propMembers
      : resolvedGroupDetails
        ? mapGroupMembersToExpenseOptions(resolvedGroupDetails.members)
        : undefined;

  const availableGroups =
    effectiveCurrentUserId && groupsState.memberUserId === effectiveCurrentUserId
      ? groupsState.items
      : [];

  const expenses =
    activeGroupId && loadState.groupId === activeGroupId ? loadState.items : [];
  const listError =
    activeGroupId && loadState.groupId === activeGroupId ? loadState.error : null;
  const isLoadingList = Boolean(
    activeGroupId && loadState.loadKey !== activeLoadKey,
  );

  const balancesSummary =
    activeGroupId && balancesState.groupId === activeGroupId
      ? balancesState.summary
      : null;
  const simplifiedDebts =
    activeGroupId && balancesState.groupId === activeGroupId
      ? balancesState.simplified
      : null;
  const balancesError =
    activeGroupId && balancesState.groupId === activeGroupId
      ? balancesState.error
      : null;
  const isLoadingBalances = Boolean(
    activeGroupId && balancesState.loadKey !== activeLoadKey,
  );

  const participantDetail =
    participantDetailKey && participantDetailState.key === participantDetailKey
      ? participantDetailState.detail
      : null;
  const participantDetailError =
    participantDetailKey && participantDetailState.key === participantDetailKey
      ? participantDetailState.error
      : null;
  const isLoadingParticipantDetail = Boolean(
    activeTab === 'balances' &&
      participantDetailKey &&
      participantDetailState.key !== participantDetailKey,
  );

  const settlements =
    activeGroupId && settlementsState.groupId === activeGroupId
      ? settlementsState.items
      : [];
  const settlementsError =
    activeGroupId && settlementsState.groupId === activeGroupId
      ? settlementsState.error
      : null;
  const isLoadingSettlements = Boolean(
    activeTab === 'settlements' &&
      activeGroupId &&
      settlementsState.loadKey !== activeSettlementLoadKey,
  );

  const triggerReload = useCallback(() => {
    setReloadNonce((n) => n + 1);
  }, []);

  function handleSelectGroupFromDropdown(nextGroupId: string) {
    setGroupInput(nextGroupId);
    setGroupInputError(null);
    setFeedbackNotice(null);
    setSubmittedGroupId(nextGroupId);
  }

  function handleLoadGroupSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = groupInput.trim();
    if (!trimmed) {
      setGroupInputError('Enter a Group UUID to load expenses.');
      return;
    }
    if (!isValidUuid(trimmed)) {
      setGroupInputError('Group ID must be a valid UUID.');
      return;
    }
    setGroupInputError(null);
    setFeedbackNotice(null);
    if (trimmed === activeGroupId) {
      triggerReload();
    } else {
      setSubmittedGroupId(trimmed);
    }
  }

  function handleOpenCreate() {
    setFormMode('create');
    setEditingExpenseId(null);
    setEditingExpense(null);
    setIsLoadingEdit(false);
    setEditLoadError(null);
    setFormSubmitError(null);
    setFormOpen(true);
  }

  async function handleOpenEdit(expenseId: string) {
    setDetailsOpen(false);
    setFormMode('edit');
    setEditingExpenseId(expenseId);
    setEditingExpense(null);
    setEditLoadError(null);
    setFormSubmitError(null);
    setIsLoadingEdit(true);
    setFormOpen(true);

    try {
      const loaded = await expenseApi.getById(expenseId);
      setEditingExpense(loaded);
    } catch (err) {
      const apiError = normalizeApiError(err);
      setEditLoadError(formatApiErrorSummary(apiError));
    } finally {
      setIsLoadingEdit(false);
    }
  }

  async function handleFormSubmit(payload: ExpenseRequest) {
    setIsSubmittingForm(true);
    setFormSubmitError(null);
    try {
      if (formMode === 'edit' && editingExpenseId) {
        const updated = await expenseApi.update(editingExpenseId, payload);
        setFormOpen(false);
        setFeedbackNotice(`Updated expense "${updated.description}".`);
        if (updated.groupId === activeGroupId) {
          triggerReload();
        } else {
          setGroupInput(updated.groupId);
          setSubmittedGroupId(updated.groupId);
        }
      } else {
        const created = await expenseApi.create(payload);
        setFormOpen(false);
        setFeedbackNotice(`Created expense "${created.description}".`);
        setGroupInputError(null);
        if (created.groupId === activeGroupId) {
          triggerReload();
        } else {
          setGroupInput(created.groupId);
          setSubmittedGroupId(created.groupId);
        }
      }
    } catch (err) {
      const apiError = normalizeApiError(err);
      setFormSubmitError(formatApiErrorSummary(apiError));
    } finally {
      setIsSubmittingForm(false);
    }
  }

  async function handleOpenDetails(expenseId: string) {
    setDetailsOpen(true);
    setDetailsExpense(null);
    setDetailsError(null);
    setIsLoadingDetails(true);
    try {
      const loaded = await expenseApi.getById(expenseId);
      setDetailsExpense(loaded);
    } catch (err) {
      const apiError = normalizeApiError(err);
      setDetailsError(formatApiErrorSummary(apiError));
    } finally {
      setIsLoadingDetails(false);
    }
  }

  function handleOpenDelete(expense: ExpenseResponse) {
    setDeleteError(null);
    setDeletingExpense(expense);
  }

  async function handleConfirmDelete() {
    if (!deletingExpense) {
      return;
    }
    setIsDeleting(true);
    setDeleteError(null);
    try {
      await expenseApi.remove(deletingExpense.id);
      const removedDescription = deletingExpense.description;
      setDeletingExpense(null);
      setFeedbackNotice(`Deleted expense "${removedDescription}".`);
      if (activeGroupId) {
        triggerReload();
      }
    } catch (err) {
      const apiError = normalizeApiError(err);
      setDeleteError(formatApiErrorSummary(apiError));
    } finally {
      setIsDeleting(false);
    }
  }

  function handleOpenSettle(transfer?: DebtTransferResponse) {
    setSettlementInitialTransfer(transfer ?? null);
    setSettlementSubmitError(null);
    setSettlementModalOpen(true);
  }

  async function handleRecordSettlement(payload: CreateSettlementRequest) {
    setIsSubmittingSettlement(true);
    setSettlementSubmitError(null);
    try {
      const recorded = await expenseApi.recordSettlement(
        payload,
        effectiveCurrentUserId,
      );
      setSettlementModalOpen(false);
      setFeedbackNotice(
        `Recorded ${recorded.status.toLowerCase()} settlement of ₹${String(recorded.amount)}.`,
      );
      triggerReload();
    } catch (err) {
      const apiError = normalizeApiError(err);
      setSettlementSubmitError(formatApiErrorSummary(apiError));
    } finally {
      setIsSubmittingSettlement(false);
    }
  }

  return (
    <div className="cu-expenses-page">
      <header className="cu-expenses-header">
        <div>
          <h1 className="cu-expenses-title">
            {resolvedGroupDetails ? `${resolvedGroupDetails.name} — Expenses` : 'Group Expenses'}
          </h1>
          <p className="cu-muted cu-expenses-subtitle">
            Track shared expenses, inspect who owes whom, simplify debts, and record settlements.
          </p>
        </div>
        <button
          type="button"
          className="cu-btn cu-btn--primary"
          onClick={handleOpenCreate}
        >
          Add Expense
        </button>
      </header>

      {!resolvedContextGroupId && (
        <section className="cu-card" aria-label="Group selection">
          <div className="cu-expenses-section-stack">
            {availableGroups.length > 0 && (
              <div className="cu-expenses-field">
                <label className="cu-expenses-label" htmlFor="member-group-select">
                  Select Group
                </label>
                <select
                  id="member-group-select"
                  className="cu-expenses-select"
                  value={
                    availableGroups.some((g) => g.groupId === activeGroupId)
                      ? activeGroupId
                      : ''
                  }
                  onChange={(e) => handleSelectGroupFromDropdown(e.target.value)}
                >
                  <option value="">Choose one of your groups...</option>
                  {availableGroups.map((group) => (
                    <option key={group.groupId} value={group.groupId}>
                      {group.name}
                    </option>
                  ))}
                </select>
              </div>
            )}

            <form className="cu-expenses-toolbar" onSubmit={handleLoadGroupSubmit} noValidate>
              <div className="cu-expenses-field cu-expenses-field--grow">
                <label className="cu-expenses-label" htmlFor="active-group-id-input">
                  Group ID (UUID)
                </label>
                <input
                  id="active-group-id-input"
                  type="text"
                  className={`cu-expenses-input cu-mono${groupInputError ? ' cu-expenses-input--error' : ''}`}
                  value={groupInput}
                  onChange={(e) => {
                    setGroupInput(e.target.value);
                    if (groupInputError) {
                      setGroupInputError(null);
                    }
                  }}
                  placeholder="Enter Group UUID to load expenses"
                />
                {groupInputError && (
                  <p className="cu-expenses-error-text" role="alert">
                    {groupInputError}
                  </p>
                )}
              </div>
              <button type="submit" className="cu-btn cu-btn--primary">
                Load Group Expenses
              </button>
            </form>
          </div>
        </section>
      )}

      {feedbackNotice && (
        <StatusNotice title="Success" message={feedbackNotice} tone="neutral" />
      )}

      <nav className="cu-expenses-tabs" aria-label="Expense sections">
        <button
          type="button"
          className={`cu-expenses-tab${activeTab === 'expenses' ? ' cu-expenses-tab--active' : ''}`}
          onClick={() => setActiveTab('expenses')}
        >
          Expenses ({expenses.length})
        </button>
        <button
          type="button"
          className={`cu-expenses-tab${activeTab === 'balances' ? ' cu-expenses-tab--active' : ''}`}
          onClick={() => setActiveTab('balances')}
        >
          Balances &amp; Simplified Debts
        </button>
        <button
          type="button"
          className={`cu-expenses-tab${activeTab === 'settlements' ? ' cu-expenses-tab--active' : ''}`}
          onClick={() => setActiveTab('settlements')}
        >
          Settlements
        </button>
      </nav>

      {activeTab === 'expenses' && (
        <>
          {listError && (
            <StatusNotice
              title="Unable to Load Group Expenses"
              message={listError}
              tone="danger"
            />
          )}

          <ExpenseSummaryBar
            expenses={expenses}
            hasGroupSelected={Boolean(activeGroupId)}
            onAddExpense={handleOpenCreate}
          />

          <ExpenseList
            expenses={expenses}
            isLoading={isLoadingList}
            hasGroupSelected={Boolean(activeGroupId)}
            members={effectiveMembers}
            onView={(id) => {
              void handleOpenDetails(id);
            }}
            onEdit={(id) => {
              void handleOpenEdit(id);
            }}
            onDelete={handleOpenDelete}
            onAddExpense={handleOpenCreate}
          />
        </>
      )}

      {activeTab === 'balances' && (
        <GroupBalancesPanel
          hasGroupSelected={Boolean(activeGroupId)}
          isLoading={isLoadingBalances}
          error={balancesError}
          summary={balancesSummary}
          simplifiedDebts={simplifiedDebts}
          selectedParticipantId={effectiveSelectedParticipantId}
          participantDetail={participantDetail}
          isLoadingParticipantDetail={isLoadingParticipantDetail}
          participantDetailError={participantDetailError}
          members={effectiveMembers}
          onSelectParticipant={setSelectedParticipantId}
          onStartSettle={handleOpenSettle}
        />
      )}

      {activeTab === 'settlements' && (
        <SettlementsPanel
          hasGroupSelected={Boolean(activeGroupId)}
          isLoading={isLoadingSettlements}
          error={settlementsError}
          settlements={settlements}
          filterByCurrentUser={filterSettlementsByMe}
          hasCurrentUser={Boolean(effectiveCurrentUserId)}
          members={effectiveMembers}
          onToggleFilter={setFilterSettlementsByMe}
          onRecordSettlement={() => handleOpenSettle()}
        />
      )}

      <ExpenseFormModal
        isOpen={formOpen}
        mode={formMode}
        initialGroupId={activeGroupId || groupInput.trim()}
        currentUserId={effectiveCurrentUserId}
        members={effectiveMembers}
        initialExpense={editingExpense}
        isLoadingInitial={isLoadingEdit}
        loadError={editLoadError}
        submitError={formSubmitError}
        isSubmitting={isSubmittingForm}
        onClose={() => {
          if (!isSubmittingForm) {
            setFormOpen(false);
          }
        }}
        onSubmit={handleFormSubmit}
      />

      <ExpenseDetailsModal
        isOpen={detailsOpen}
        isLoading={isLoadingDetails}
        error={detailsError}
        expense={detailsExpense}
        members={effectiveMembers}
        onClose={() => setDetailsOpen(false)}
        onEdit={(id) => {
          void handleOpenEdit(id);
        }}
      />

      <DeleteExpenseDialog
        expense={deletingExpense}
        isDeleting={isDeleting}
        error={deleteError}
        onCancel={() => {
          if (!isDeleting) {
            setDeletingExpense(null);
          }
        }}
        onConfirm={() => {
          void handleConfirmDelete();
        }}
      />

      <RecordSettlementModal
        isOpen={settlementModalOpen}
        groupId={activeGroupId}
        initialTransfer={settlementInitialTransfer}
        balances={balancesSummary?.balances ?? []}
        members={effectiveMembers}
        submitError={settlementSubmitError}
        isSubmitting={isSubmittingSettlement}
        onClose={() => {
          if (!isSubmittingSettlement) {
            setSettlementModalOpen(false);
          }
        }}
        onSubmit={handleRecordSettlement}
      />
    </div>
  );
}
