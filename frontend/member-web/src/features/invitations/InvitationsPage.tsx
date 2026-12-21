import { useEffect, useState } from 'react';
import { MailIcon } from '../../shared/components/Icons';
import { EmptyState } from '../../shared/components/EmptyState';
import { PageHeader } from '../../shared/components/PageHeader';
import { StatusNotice } from '../../shared/components/StatusNotice';
import { invitationsApi } from './api/invitationsApi';
import { InvitationCard } from './components/InvitationCard';
import type { Invitation } from './types';

interface InvitationsPageProps {
  /**
   * Invitation ids to display. When empty, the page automatically lists
   * received invitations via GET /api/invitations?inviteeUserId={actingUserId}.
   */
  invitationIds: string[];
  /**
   * Identity answering the invitation. Kept as a prop because the current
   * API contract passes actingUserId on accept/reject.
   */
  actingUserId: string;
}

type EntryState = 'loading' | 'ready' | 'error';

interface InvitationEntry {
  invitationId: string;
  state: EntryState;
  invitation: Invitation | null;
  error: string;
}

/**
 * Invitations feature page: loads received invitations, renders polished cards
 * with accept/decline actions, and keeps one-in-flight protection per action.
 */
export function InvitationsPage({ invitationIds, actingUserId }: InvitationsPageProps) {
  const [entries, setEntries] = useState<InvitationEntry[]>(() =>
    invitationIds.map((invitationId) => ({
      invitationId,
      state: 'loading' as EntryState,
      invitation: null,
      error: '',
    })),
  );
  const [listLoading, setListLoading] = useState<boolean>(invitationIds.length === 0);
  const [listError, setListError] = useState<string>('');
  const [processingId, setProcessingId] = useState<string | null>(null);
  const [notice, setNotice] = useState<string>('');
  const [actionError, setActionError] = useState<string>('');

  useEffect(() => {
    let cancelled = false;

    const loadAll = async () => {
      if (invitationIds.length === 0) {
        setListLoading(true);
        setListError('');
        try {
          const listed = await invitationsApi.listInvitationsForUser(actingUserId);
          if (!cancelled) {
            setEntries(
              listed.map((invitation) => ({
                invitationId: invitation.invitationId,
                state: 'ready' as EntryState,
                invitation,
                error: '',
              })),
            );
          }
        } catch (error) {
          if (!cancelled) {
            setEntries([]);
            setListError(
              error instanceof Error ? error.message : 'Unable to load invitations.',
            );
          }
        } finally {
          if (!cancelled) {
            setListLoading(false);
          }
        }
        return;
      }

      setListLoading(false);
      setListError('');
      const results = await Promise.all(
        invitationIds.map(async (invitationId): Promise<InvitationEntry> => {
          try {
            const invitation = await invitationsApi.getInvitationById(invitationId);
            return { invitationId, state: 'ready' as EntryState, invitation, error: '' };
          } catch (error) {
            return {
              invitationId,
              state: 'error' as EntryState,
              invitation: null,
              error: error instanceof Error ? error.message : 'Unable to load invitation.',
            };
          }
        }),
      );

      if (!cancelled) {
        setEntries(results);
      }
    };

    void loadAll();

    return () => {
      cancelled = true;
    };
  }, [invitationIds, actingUserId]);

  function applyUpdatedInvitation(updated: Invitation) {
    setEntries((previous) =>
      previous.map((entry) =>
        entry.invitationId === updated.invitationId
          ? { ...entry, state: 'ready', invitation: updated, error: '' }
          : entry,
      ),
    );
  }

  async function runAction(
    invitationId: string,
    action: (id: string, payload: { actingUserId: string }) => Promise<Invitation>,
    successMessage: string,
  ) {
    setProcessingId(invitationId);
    setActionError('');
    setNotice('');

    try {
      const updated = await action(invitationId, { actingUserId });
      applyUpdatedInvitation(updated);
      setNotice(successMessage);
    } catch (error) {
      setActionError(error instanceof Error ? error.message : 'Unable to update the invitation.');
    } finally {
      setProcessingId(null);
    }
  }

  const hasAnyEntry = entries.length > 0;
  const readyInvitations = entries
    .map((entry) => entry.invitation)
    .filter((inv): inv is Invitation => inv !== null);
  const pendingCount = readyInvitations.filter((inv) => inv.status === 'PENDING').length;

  return (
    <div className="cu-stack">
      <PageHeader
        title="Invitations"
        subtitle="Review group invitations you have received and respond in one place."
      />

      {notice ? (
        <div className="cu-notice cu-notice--success" role="status">
          {notice}
        </div>
      ) : null}

      {actionError ? (
        <StatusNotice title="Could not update invitation" message={actionError} tone="danger" />
      ) : null}

      {listError ? (
        <StatusNotice title="Invitations unavailable" message={listError} tone="danger" />
      ) : null}

      {listLoading ? (
        <StatusNotice title="Loading invitations" message="Fetching your invitations..." />
      ) : hasAnyEntry ? (
        <section aria-label="Received invitations">
          <div className="cu-section-header">
            <h2 className="cu-section-title">Received invitations</h2>
            <div className="cu-inv-summary-badges">
              {pendingCount > 0 ? (
                <span className="cu-badge cu-badge--warning">{pendingCount} pending</span>
              ) : null}
              <span className="cu-badge">{entries.length} total</span>
            </div>
          </div>

          <ul className="cu-inv-list" aria-label="Invitations">
            {entries.map((entry) => (
              <li key={entry.invitationId}>
                {entry.state === 'loading' ? (
                  <StatusNotice title="Loading invitation" message="Fetching invitation details..." />
                ) : null}
                {entry.state === 'error' ? (
                  <StatusNotice
                    title={`Invitation ${entry.invitationId} unavailable`}
                    message={entry.error}
                    tone="danger"
                  />
                ) : null}
                {entry.state === 'ready' && entry.invitation ? (
                  <InvitationCard
                    invitation={entry.invitation}
                    processing={processingId === entry.invitation.invitationId}
                    onAccept={(id) =>
                      void runAction(
                        id,
                        (invitationId, payload) =>
                          invitationsApi.acceptInvitation(invitationId, payload),
                        'Invitation accepted. You are now a member of the group.',
                      )
                    }
                    onReject={(id) =>
                      void runAction(
                        id,
                        (invitationId, payload) =>
                          invitationsApi.rejectInvitation(invitationId, payload),
                        'Invitation declined.',
                      )
                    }
                  />
                ) : null}
              </li>
            ))}
          </ul>
        </section>
      ) : !listError ? (
        <EmptyState
          icon={<MailIcon size={22} />}
          title="No invitations yet"
          description="You do not have any group invitations right now. When a group owner invites you, it will appear here."
          action={
            <a href="/groups" className="cu-btn cu-btn--sm">
              View my groups
            </a>
          }
        />
      ) : null}
    </div>
  );
}
