import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { expenseApi } from '../../features/expenses/api/expenseApi';
import { formatPaiseAsRupees, parseSignedRupeesToPaise } from '../../features/expenses/utils/money';
import { groupsApi } from '../../features/groups/api/groupsApi';
import type { GroupDetails, GroupSummary } from '../../features/groups/types';
import { getMemberInitials } from '../../features/groups/utils/memberProfiles';
import { invitationsApi } from '../../features/invitations/api/invitationsApi';
import type { Invitation } from '../../features/invitations/types';
import { mediaApi } from '../../features/media/api/mediaApi';
import type { MediaItemResponse } from '../../features/media/types/media';
import { fetchCurrentUserProfile, fetchUsersBatch } from '../../features/profile/api/profileApi';
import { EmptyState } from '../../shared/components/EmptyState';
import {
  ArrowRightIcon,
  ImageIcon,
  MailIcon,
  UsersIcon,
} from '../../shared/components/Icons';
import { useAuth } from '../providers/authContext';

const GROUP_THEMES = [
  { cover: 'linear-gradient(135deg, #5B3DF5 0%, #8B6CFF 100%)', chip: '#FFC53D' },
  { cover: 'linear-gradient(135deg, #FF6B5E 0%, #FF9680 100%)', chip: '#FFE599' },
  { cover: 'linear-gradient(135deg, #17B890 0%, #52D6B4 100%)', chip: '#FFC53D' },
  { cover: 'linear-gradient(135deg, #FFC53D 0%, #FFD977 100%)', chip: '#FF9E94' },
  { cover: 'linear-gradient(135deg, #221638 0%, #4E347E 100%)', chip: '#52D6B4' },
];

const AVATAR_COLORS = ['#FFC53D', '#FF9B91', '#6EE7C7', '#C4B5FD', '#FDE68A'];

function getGreeting(): string {
  const hour = new Date().getHours();
  if (hour < 12) return 'Good morning';
  if (hour < 18) return 'Good afternoon';
  return 'Good evening';
}

function getFallbackFirstName(email?: string): string | null {
  if (!email) return null;
  const local = email.split('@')[0]?.replace(/[._-]+/g, ' ').trim();
  if (!local) return null;
  const first = local.split(/\s+/)[0];
  return first ? first.charAt(0).toUpperCase() + first.slice(1) : null;
}

interface HomeGroupCardData {
  summary: GroupSummary;
  memberCount: number;
  avatarInitials: string[];
}

export function DashboardPlaceholderPage() {
  const { isAuthenticated, user } = useAuth();
  const greeting = getGreeting();

  const [displayName, setDisplayName] = useState<string | null>(null);
  const [groupCards, setGroupCards] = useState<HomeGroupCardData[]>([]);
  const [invitations, setInvitations] = useState<Invitation[]>([]);
  const [recentPhotos, setRecentPhotos] = useState<MediaItemResponse[]>([]);
  const [totalYouAreOwedPaise, setTotalYouAreOwedPaise] = useState(0n);
  const [totalYouOwePaise, setTotalYouOwePaise] = useState(0n);
  const [loadedForUser, setLoadedForUser] = useState<string | null>(null);

  const activeUserId = isAuthenticated && user?.id ? user.id : null;
  const loading = Boolean(activeUserId) && loadedForUser !== activeUserId;

  useEffect(() => {
    if (!activeUserId) {
      return;
    }

    let cancelled = false;

    async function loadHomeData(userId: string) {
      const [profileRes, groupsRes, invitesRes] = await Promise.allSettled([
        fetchCurrentUserProfile(),
        groupsApi.listGroupsForMember(userId),
        invitationsApi.listInvitationsForUser(userId),
      ]);

      if (cancelled) return;

      if (profileRes.status === 'fulfilled' && profileRes.value?.fullName?.trim()) {
        setDisplayName(profileRes.value.fullName.trim());
      } else {
        setDisplayName(null);
      }

      const loadedGroups =
        groupsRes.status === 'fulfilled' && Array.isArray(groupsRes.value)
          ? groupsRes.value
          : [];
      const loadedInvites =
        invitesRes.status === 'fulfilled' && Array.isArray(invitesRes.value)
          ? invitesRes.value
          : [];
      setInvitations(loadedInvites);

      const topGroups = loadedGroups.slice(0, 6);
      const detailResults = await Promise.allSettled(
        topGroups.map((g) => groupsApi.getGroupById(g.groupId)),
      );
      if (cancelled) return;

      const detailsById = new Map<string, GroupDetails>();
      const allMemberIds = new Set<string>();
      detailResults.forEach((result, idx) => {
        if (result.status === 'fulfilled' && result.value) {
          const d = result.value;
          detailsById.set(topGroups[idx].groupId, d);
          d.members.slice(0, 4).forEach((m) => allMemberIds.add(m.userId));
        }
      });

      const profilesById = new Map<string, { fullName: string; email: string }>();
      if (allMemberIds.size > 0) {
        try {
          const batch = await fetchUsersBatch(Array.from(allMemberIds));
          for (const p of batch) {
            profilesById.set(p.userId, { fullName: p.fullName, email: p.email });
          }
        } catch {
          // Non-blocking fallback
        }
      }

      if (cancelled) return;

      const cards: HomeGroupCardData[] = topGroups.map((summary) => {
        const d = detailsById.get(summary.groupId);
        const members = d?.members ?? [];
        const avatarInitials = members.slice(0, 4).map((m) => {
          const prof = profilesById.get(m.userId);
          return getMemberInitials(prof?.fullName, prof?.email) ?? 'M';
        });
        return {
          summary,
          memberCount: members.length,
          avatarInitials,
        };
      });
      setGroupCards(cards);

      // Compute "You owe" / "You are owed" totals across groups (non-blocking)
      let owedPaise = 0n;
      let owePaise = 0n;
      const balanceResults = await Promise.allSettled(
        topGroups.map((g) => expenseApi.getGroupBalances(g.groupId)),
      );
      for (const res of balanceResults) {
        if (res.status === 'fulfilled' && res.value?.balances) {
          const mine = res.value.balances.find(
            (b) => b.userId.toLowerCase() === userId.toLowerCase(),
          );
          if (mine) {
            const net = parseSignedRupeesToPaise(mine.netBalance) ?? 0n;
            if (net > 0n) {
              owedPaise += net;
            } else if (net < 0n) {
              owePaise += -net;
            }
          }
        }
      }

      if (!cancelled) {
        setTotalYouAreOwedPaise(owedPaise);
        setTotalYouOwePaise(owePaise);
      }

      // Fetch recent photos from the user's first group (non-blocking)
      if (topGroups.length > 0) {
        try {
          const mediaPage = await mediaApi.listGroupMedia(topGroups[0].groupId, {
            page: 0,
            size: 4,
          });
          if (!cancelled) {
            setRecentPhotos(Array.isArray(mediaPage.items) ? mediaPage.items : []);
          }
        } catch {
          if (!cancelled) setRecentPhotos([]);
        }
      } else if (!cancelled) {
        setRecentPhotos([]);
      }

      if (!cancelled) {
        setLoadedForUser(userId);
      }
    }

    void loadHomeData(activeUserId);

    return () => {
      cancelled = true;
    };
  }, [activeUserId]);

  const pendingInvitations = (activeUserId ? invitations : []).filter(
    (inv) => inv.status === 'PENDING',
  );
  const firstName =
    displayName?.split(/\s+/)[0] ?? getFallbackFirstName(user?.email);

  return (
    <div className="cu-home-stack">
      {/* Greeting Hero */}
      <section className="cu-home-hero" aria-labelledby="dashboard-welcome-heading">
        <div>
          <span className="cu-badge cu-badge--sunflower">Trips • Dinners • Weekends</span>
          <h1 id="dashboard-welcome-heading" className="cu-home-hero-title">
            {isAuthenticated && user
              ? firstName
                ? `${greeting}, ${firstName} — welcome back`
                : `${greeting}, welcome back`
              : `${greeting}, welcome to CircleUp`}
          </h1>
          <p className="cu-home-hero-sub">
            Keep your friend groups, shared memories, and split bills together in one lively space.
          </p>
        </div>

        <div className="cu-home-hero-actions">
          {isAuthenticated ? (
            <>
              <Link to="/groups" className="cu-btn cu-btn--primary">
                <span>My Groups</span>
                <ArrowRightIcon size={16} />
              </Link>
              <Link to="/expenses" className="cu-btn">
                Add Expense
              </Link>
            </>
          ) : (
            <>
              <Link to="/login" className="cu-btn cu-btn--primary">
                Sign In
              </Link>
              <Link to="/register" className="cu-btn">
                Create Account
              </Link>
            </>
          )}
        </div>
      </section>

      {/* Group Cards First */}
      <section aria-labelledby="home-groups-heading">
        <div className="cu-section-header">
          <h2 id="home-groups-heading" className="cu-section-title">
            My Groups
          </h2>
          {!loading && groupCards.length > 0 ? (
            <Link to="/groups" className="cu-btn cu-btn--ghost cu-btn--sm">
              See all
            </Link>
          ) : null}
        </div>

        {loading ? (
          <div className="cu-home-groups-grid" aria-label="Loading groups">
            {[0, 1, 2].map((idx) => (
              <div key={idx} className="cu-card" style={{ padding: 0, overflow: 'hidden' }}>
                <span className="cu-skeleton" style={{ height: '76px', borderRadius: 0 }} />
                <div style={{ padding: '1rem', display: 'flex', flexDirection: 'column', gap: '0.5rem' }}>
                  <span className="cu-skeleton" style={{ width: '58%', height: '18px' }} />
                  <span className="cu-skeleton" style={{ width: '82%', height: '14px' }} />
                </div>
              </div>
            ))}
          </div>
        ) : groupCards.length > 0 ? (
          <div className="cu-home-groups-grid">
            {groupCards.map((card, index) => {
              const theme = GROUP_THEMES[index % GROUP_THEMES.length];
              const overflowCount = Math.max(0, card.memberCount - card.avatarInitials.length);
              return (
                <Link
                  key={card.summary.groupId}
                  to={`/groups/${card.summary.groupId}/expenses`}
                  className="cu-home-group-card"
                >
                  <div className="cu-home-group-cover" style={{ background: theme.cover }}>
                    <span
                      className="cu-badge"
                      style={{ background: 'rgba(255,255,255,0.92)', color: '#221638', fontWeight: 700 }}
                    >
                      {card.memberCount > 0
                        ? `${card.memberCount} ${card.memberCount === 1 ? 'member' : 'members'}`
                        : 'Group'}
                    </span>
                  </div>
                  <div className="cu-home-group-body">
                    <div className="cu-avatar-stack" aria-hidden="true">
                      {(card.avatarInitials.length > 0 ? card.avatarInitials : ['C']).map(
                        (initials, i) => (
                          <span
                            key={`${card.summary.groupId}-av-${i}`}
                            className="cu-avatar-chip"
                            style={{ backgroundColor: AVATAR_COLORS[(index + i) % AVATAR_COLORS.length] }}
                          >
                            {initials}
                          </span>
                        ),
                      )}
                      {overflowCount > 0 ? (
                        <span className="cu-avatar-chip cu-avatar-chip--more">
                          +{overflowCount}
                        </span>
                      ) : null}
                    </div>
                    <div>
                      <h3 className="cu-home-group-name">{card.summary.name}</h3>
                      <p className="cu-home-group-desc">
                        {card.summary.description || 'Shared trips, dinners, and memories.'}
                      </p>
                    </div>
                  </div>
                </Link>
              );
            })}
          </div>
        ) : (
          <div className="cu-card">
            <EmptyState
              icon={<UsersIcon size={22} />}
              title="No groups yet"
              description="Start your first circle for a weekend trip, dinner club, or flatshare."
              action={
                <Link to="/groups" className="cu-btn cu-btn--primary cu-btn--sm">
                  Create a Group
                </Link>
              }
            />
          </div>
        )}
      </section>

      {/* You owe / You are owed */}
      <section aria-labelledby="home-balances-heading">
        <div className="cu-section-header">
          <h2 id="home-balances-heading" className="cu-section-title">
            Your Balance
          </h2>
          <Link to="/expenses" className="cu-btn cu-btn--ghost cu-btn--sm">
            Open Expenses
          </Link>
        </div>

        {loading ? (
          <div className="cu-home-balance-grid">
            <span className="cu-skeleton" style={{ height: '94px', borderRadius: '18px' }} />
            <span className="cu-skeleton" style={{ height: '94px', borderRadius: '18px' }} />
          </div>
        ) : (
          <div className="cu-home-balance-grid">
            <div className="cu-home-balance-card cu-home-balance-card--owed">
              <span className="cu-home-balance-label">You are owed</span>
              <p className="cu-home-balance-value">{formatPaiseAsRupees(totalYouAreOwedPaise)}</p>
            </div>
            <div className="cu-home-balance-card cu-home-balance-card--owe">
              <span className="cu-home-balance-label">You owe</span>
              <p className="cu-home-balance-value">{formatPaiseAsRupees(totalYouOwePaise)}</p>
            </div>
          </div>
        )}
      </section>

      {/* Pending Invites & Recent Photos */}
      <section className="cu-home-lower-grid" aria-label="Invites and recent photos">
        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Pending Invitations</h2>
            <span className={pendingInvitations.length > 0 ? 'cu-badge cu-badge--coral' : 'cu-badge'}>
              {pendingInvitations.length} pending
            </span>
          </div>

          {loading ? (
            <div className="cu-stack">
              <span className="cu-skeleton" style={{ height: '54px' }} />
              <span className="cu-skeleton" style={{ height: '54px' }} />
            </div>
          ) : pendingInvitations.length > 0 ? (
            <div className="cu-stack">
              {pendingInvitations.slice(0, 3).map((inv) => (
                <div key={inv.invitationId} className="cu-home-invite-row">
                  <div>
                    <p className="cu-home-invite-title">
                      {inv.groupName?.trim() || 'Group invitation'}
                    </p>
                    <p className="cu-home-invite-sub">
                      Invited by {inv.inviterName?.trim() || 'Group administrator'}
                    </p>
                  </div>
                  <Link to="/invitations" className="cu-btn cu-btn--sm">
                    View
                  </Link>
                </div>
              ))}
              <Link to="/invitations" className="cu-btn cu-btn--primary cu-btn--sm">
                Review invitations
              </Link>
            </div>
          ) : (
            <EmptyState
              icon={<MailIcon size={20} />}
              title="All caught up"
              description="Invites from friends to join new groups will pop up right here."
              action={
                <Link to="/invitations" className="cu-btn cu-btn--sm">
                  Open Invitations
                </Link>
              }
            />
          )}
        </article>

        <article className="cu-card">
          <div className="cu-panel-header">
            <h2 className="cu-panel-title">Recent Photos</h2>
            <Link to="/media" className="cu-btn cu-btn--ghost cu-btn--sm">
              Albums
            </Link>
          </div>

          {loading ? (
            <div className="cu-home-photos-grid">
              {[0, 1, 2, 3].map((i) => (
                <span key={i} className="cu-skeleton" style={{ aspectRatio: '4 / 3' }} />
              ))}
            </div>
          ) : recentPhotos.length > 0 ? (
            <div className="cu-home-photos-grid">
              {recentPhotos.slice(0, 4).map((item) => (
                <Link
                  key={item.id}
                  to={`/media/albums/${item.albumId}`}
                  className="cu-home-photo-tile"
                >
                  <ImageIcon size={22} />
                  <span>{item.caption || item.originalFilename}</span>
                </Link>
              ))}
            </div>
          ) : (
            <EmptyState
              icon={<ImageIcon size={20} />}
              title="No photos yet"
              description="Drop in snapshots from your latest trip, dinner, or weekend hangout."
              action={
                <Link to="/media" className="cu-btn cu-btn--primary cu-btn--sm">
                  Open Media
                </Link>
              }
            />
          )}
        </article>
      </section>
    </div>
  );
}
