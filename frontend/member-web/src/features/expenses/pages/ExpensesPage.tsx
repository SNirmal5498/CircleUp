import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import { useAuth } from '../../../app/providers/authContext';
import { normalizeApiError } from '../../../shared/api/apiError';
import { StatusNotice } from '../../../shared/components/StatusNotice';
import { expenseApi } from '../api/expenseApi';
import { DeleteExpenseDialog } from '../components/DeleteExpenseDialog';
import { ExpenseDetailsModal } from '../components/ExpenseDetailsModal';
import { ExpenseFormModal } from '../components/ExpenseFormModal';
import { ExpenseList } from '../components/ExpenseList';
import { ExpenseSummaryBar } from '../components/ExpenseSummaryBar';
import type {
  ExpenseMemberOption,
  ExpenseRequest,
  ExpenseResponse,
} from '../types/expense';
import { formatApiErrorSummary, isValidUuid } from '../utils/validation';
import '../styles/expenses.css';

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
  members,
  currentUserId: propCurrentUserId,
}: ExpensesPageProps) {
  const { groupId: paramGroupId } = useParams<{ groupId?: string }>();
  const [searchParams] = useSearchParams();
  const { user } = useAuth();

  const resolvedContextGroupId =
    (propGroupId ?? paramGroupId ?? searchParams.get('groupId') ?? '').trim();
  const effectiveCurrentUserId = propCurrentUserId ?? user?.id;

  const [groupInput, setGroupInput] = useState(resolvedContextGroupId);
  const [submittedGroupId, setSubmittedGroupId] = useState('');
  const [groupInputError, setGroupInputError] = useState<string | null>(null);
  const [reloadNonce, setReloadNonce] = useState(0);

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

  const expenses =
    activeGroupId && loadState.groupId === activeGroupId ? loadState.items : [];
  const listError =
    activeGroupId && loadState.groupId === activeGroupId ? loadState.error : null;
  const isLoadingList = Boolean(
    activeGroupId && loadState.loadKey !== activeLoadKey,
  );

  const triggerReload = useCallback(() => {
    setReloadNonce((n) => n + 1);
  }, []);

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

  return (
    <div className="cu-expenses-page">
      <header className="cu-expenses-header">
        <div>
          <h1 className="cu-expenses-title">Group Expenses</h1>
          <p className="cu-muted cu-expenses-subtitle">
            Track shared expenses and review exact equal, fixed, percentage, or custom splits.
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
        </section>
      )}

      {feedbackNotice && (
        <StatusNotice title="Success" message={feedbackNotice} tone="neutral" />
      )}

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
        members={members}
        onView={(id) => {
          void handleOpenDetails(id);
        }}
        onEdit={(id) => {
          void handleOpenEdit(id);
        }}
        onDelete={handleOpenDelete}
        onAddExpense={handleOpenCreate}
      />

      <ExpenseFormModal
        isOpen={formOpen}
        mode={formMode}
        initialGroupId={activeGroupId || groupInput.trim()}
        currentUserId={effectiveCurrentUserId}
        members={members}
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
        members={members}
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
    </div>
  );
}
