import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { expenseApi } from '../../../features/expenses/api/expenseApi';
import type { ExpenseResponse } from '../../../features/expenses/types/expense';
import { groupsApi } from '../../../features/groups/api/groupsApi';
import type { GroupSummary } from '../../../features/groups/types';
import { AuthContext } from '../../providers/authContext';
import { ProtectedWorkspacePlaceholderPage } from '../ProtectedWorkspacePlaceholderPage';

const USER_ID = '11111111-1111-1111-1111-111111111111';
const GROUP_ID = '22222222-2222-2222-2222-222222222222';

const mockAuth = {
  status: 'authenticated' as const,
  isAuthenticated: true,
  user: { id: USER_ID, email: 'member@example.com', roles: ['ROLE_USER'] },
  accessToken: 'tok',
  hasRole: () => false,
  login: vi.fn(),
  register: vi.fn(),
  logout: vi.fn(),
  refreshSession: vi.fn(),
  setSession: vi.fn(),
  clearSession: vi.fn(),
};

const sampleGroup: GroupSummary = {
  groupId: GROUP_ID,
  name: 'Weekend Crew',
  description: 'Friends',
  createdByUserId: USER_ID,
  createdAt: '2026-12-20T10:00:00Z',
  status: 'ACTIVE',
  archivedAt: null,
  updatedAt: '2026-12-20T10:00:00Z',
};

const sampleExpense: ExpenseResponse = {
  id: '33333333-3333-3333-3333-333333333333',
  groupId: GROUP_ID,
  description: 'Cab Ride',
  totalAmount: '45.50',
  splitType: 'EQUAL',
  paidByUserId: USER_ID,
  expenseDate: '2026-12-21',
  splits: [],
  createdAt: '2026-12-21T10:00:00Z',
  updatedAt: '2026-12-21T10:00:00Z',
};

describe('ProtectedWorkspacePlaceholderPage', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('loads live groups and expenses with totals and links', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockResolvedValue([sampleGroup]);
    vi.spyOn(expenseApi, 'listByGroup').mockResolvedValue([sampleExpense]);

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter>
          <ProtectedWorkspacePlaceholderPage />
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    await waitFor(() => {
      expect(screen.getByText('Weekend Crew')).toBeInTheDocument();
      expect(screen.getByText('Cab Ride')).toBeInTheDocument();
    });

    expect(screen.getByText('1 group')).toBeInTheDocument();
    expect(screen.getByText(/1 expense · 45\.50/)).toBeInTheDocument();
    // Only Upcoming Schedule retains Coming soon
    expect(screen.getAllByText('Coming soon')).toHaveLength(1);
  });

  it('shows error notice when group loading fails', async () => {
    vi.spyOn(groupsApi, 'listGroupsForMember').mockRejectedValue(new Error('Network down'));

    render(
      <AuthContext.Provider value={mockAuth}>
        <MemoryRouter>
          <ProtectedWorkspacePlaceholderPage />
        </MemoryRouter>
      </AuthContext.Provider>,
    );

    await waitFor(() => {
      expect(screen.getByText('Could not load groups')).toBeInTheDocument();
      expect(screen.getByText('Network down')).toBeInTheDocument();
    });
  });
});
