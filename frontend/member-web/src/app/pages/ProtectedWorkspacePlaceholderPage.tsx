import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { expenseApi } from '../../features/expenses/api/expenseApi';
import type { ExpenseResponse } from '../../features/expenses/types/expense';
import { groupsApi } from '../../features/groups/api/groupsApi';
import type { GroupSummary } from '../../features/groups/types';
import { EmptyState } from '../../shared/components/EmptyState';
import {
  CalendarIcon,
  CheckCircleIcon,
  UsersIcon,
  WalletIcon,
} from '../../shared/components/Icons';
import { PageHeader } from '../../shared/components/PageHeader';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { useAuth } from '../providers/authContext';

function getInitial(email?: string): string {
  const trimmed = email?.trim() ?? '';
  return trimmed.length > 0 ? trimmed.charAt(0).toUpperCase() : 'M';
}

function parseAmount(raw: string | number | undefined): number {
  if (typeof raw === 'number' && Number.isFinite(raw)) return raw;
  if (typeof raw === 'string') {
    const parsed = Number.parseFloat(raw);
    return Number.isFinite(parsed) ? parsed : 0;
  }
  return 0;
}

interface WorkspaceData {
  userId: string;
  groups: GroupSummary[];
  expenses: ExpenseResponse[];
  groupsError: string | null;
  expensesError: string | null;
}

export function ProtectedWorkspacePlaceholderPage() {
  const { user } = useAuth();
  const activeUserId = user?.id?.trim() ? user.id : null;
  const [data, setData] = useState<WorkspaceData | null>(null);

  useEffect(() => {
    if (!activeUserId) {
      return;
    }

    let cancelled = false;
    groupsApi
      .listGroupsForMember(activeUserId)
      .then(async (loadedGroups) => {
        if (cancelled) return;
        const safeGroups = Array.isArray(loadedGroups) ? loadedGroups : [];
        if (safeGroups.length === 0) {
          setData({
            userId: activeUserId,
            groups: [],
            expenses: [],
            groupsError: null,
            expensesError: null,
          });
          return;
        }

        const results = await Promise.allSettled(
          safeGroups.slice(0, 5).map((group) => expenseApi.listByGroup(group.groupId)),
        );
        if (cancelled) return;

        const allExpenses: ExpenseResponse[] = [];
        let anyExpenseError = false;
        for (const result of results) {
          if (result.status === 'fulfilled' && Array.isArray(result.value)) {
            allExpenses.push(...result.value);
          } else {
            anyExpenseError = true;
          }
        }
        allExpenses.sort((a, b) => (b.expenseDate ?? '').localeCompare(a.expenseDate ?? ''));

        setData({
          userId: activeUserId,
          groups: safeGroups,
          expenses: allExpenses,
          groupsError: null,
          expensesError: anyExpenseError ? 'Some group expenses could not be loaded.' : null,
        });
      })
      .catch((error: unknown) => {
        if (cancelled) return;
        setData({
          userId: activeUserId,
          groups: [],
          expenses: [],
          groupsError:
            error instanceof Error && error.message
              ? error.message
              : 'Unable to load groups right now.',
          expensesError: null,
        });
      });

    return () => {
      cancelled = true;
    };
  }, [activeUserId]);

  const loading = Boolean(activeUserId) && data?.userId !== activeUserId;
  const groups = data?.userId === activeUserId ? data.groups : [];
  const expenses = data?.userId === activeUserId ? data.expenses : [];
  const groupsError = data?.userId === activeUserId ? data.groupsError : null;
  const expensesError = data?.userId === activeUserId ? data.expensesError : null;

  const groupNameById = new Map(groups.map((group) => [group.groupId, group.name]));
  const totalExpenses = expenses.reduce((sum, item) => sum + parseAmount(item.totalAmount), 0);

  return (
    <div className="cu-stack">
      <PageHeader
        title="Member Workspace"
        subtitle="Your personal hub for signed-in CircleUp activity and shared spaces."
        actions={
          <Link to="/dashboard" className="cu-btn cu-btn--sm">
            Back to Dashboard
          </Link>
        }
      />

      <section className="cu-card" aria-label="Account summary">
        <div className="cu-workspace-profile">
          <span className="cu-workspace-avatar" aria-hidden="true">
            {getInitial(user?.email)}
          </span>
          <div className="cu-workspace-meta">
            <p className="cu-workspace-email">{user?.email ?? 'Authenticated member'}</p>
            <p className="cu-workspace-sub">
              You are signed in with live access to your groups, expenses, media, and profile.
            </p>
          </div>
          <span className="cu-badge cu-badge--success">
            <CheckCircleIcon size={12} />
            <span>Active session</span>
          </span>
        </div>
      </section>

      <section className="cu-dashboard-grid" aria-label="Workspace modules">
        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Your Groups</h2>
            <span className="cu-badge">
              {loading
                ? 'Loading...'
                : `${groups.length} ${groups.length === 1 ? 'group' : 'groups'}`}
            </span>
          </div>
          {loading ? (
            <StatusNotice title="Loading groups" message="Fetching your groups..." />
          ) : groupsError ? (
            <StatusNotice title="Could not load groups" message={groupsError} tone="danger" />
          ) : groups.length === 0 ? (
            <EmptyState
              icon={<UsersIcon size={20} />}
              title="No groups connected yet"
              description="Create your first group to start sharing expenses and media."
              action={
                <Link to="/groups" className="cu-btn cu-btn--primary cu-btn--sm">
                  Go to Groups
                </Link>
              }
            />
          ) : (
            <div className="cu-stack">
              {groups.slice(0, 5).map((group) => (
                <div key={group.groupId} className="cu-panel-header">
                  <div>
                    <div style={{ fontWeight: 600 }}>{group.name}</div>
                    <span className="cu-muted" style={{ fontSize: '0.8rem' }}>
                      Status: {group.status}
                    </span>
                  </div>
                  <div style={{ display: 'flex', gap: '0.5rem' }}>
                    <Link to={`/groups/${group.groupId}/expenses`} className="cu-btn cu-btn--sm">
                      Expenses
                    </Link>
                    <Link to={`/media?groupId=${group.groupId}`} className="cu-btn cu-btn--sm">
                      Media
                    </Link>
                  </div>
                </div>
              ))}
              <Link to="/groups" className="cu-btn cu-btn--sm">
                Manage all groups
              </Link>
            </div>
          )}
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Shared Plans &amp; Expenses</h2>
            <span className="cu-badge">
              {loading
                ? 'Loading...'
                : `${expenses.length} ${expenses.length === 1 ? 'expense' : 'expenses'} · ${totalExpenses.toFixed(2)}`}
            </span>
          </div>
          {loading ? (
            <StatusNotice title="Loading expenses" message="Fetching recent group expenses..." />
          ) : expensesError && expenses.length === 0 ? (
            <StatusNotice title="Could not load expenses" message={expensesError} tone="warning" />
          ) : expenses.length === 0 ? (
            <EmptyState
              icon={<WalletIcon size={20} />}
              title="No shared expenses yet"
              description="Track balances, split receipts, and stay organized with your friends."
              action={
                <Link to="/expenses" className="cu-btn cu-btn--primary cu-btn--sm">
                  Open Expenses
                </Link>
              }
            />
          ) : (
            <div className="cu-stack">
              {expensesError && (
                <StatusNotice title="Partial expense data" message={expensesError} tone="warning" />
              )}
              {expenses.slice(0, 5).map((expense) => (
                <div key={expense.id} className="cu-panel-header">
                  <div>
                    <div style={{ fontWeight: 600 }}>{expense.description}</div>
                    <span className="cu-muted" style={{ fontSize: '0.8rem' }}>
                      {groupNameById.get(expense.groupId) ?? 'Group'} · {expense.expenseDate}
                    </span>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '0.5rem' }}>
                    <span style={{ fontWeight: 600 }}>{parseAmount(expense.totalAmount).toFixed(2)}</span>
                    <Link to={`/groups/${expense.groupId}/expenses`} className="cu-btn cu-btn--sm">
                      View
                    </Link>
                  </div>
                </div>
              ))}
              <Link to="/expenses" className="cu-btn cu-btn--sm">
                Open Expenses
              </Link>
            </div>
          )}
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Upcoming Schedule</h2>
            <span className="cu-badge">Coming soon</span>
          </div>
          <EmptyState
            icon={<CalendarIcon size={20} />}
            title="Your schedule is clear"
            description="Events and meetups you join across CircleUp will be summarized here."
          />
        </article>
      </section>
    </div>
  );
}
