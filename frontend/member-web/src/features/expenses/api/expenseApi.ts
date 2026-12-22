import { httpClient } from '../../../shared/api/httpClient';
import type {
  CreateSettlementRequest,
  ExpenseMemberOption,
  ExpenseRequest,
  ExpenseResponse,
  GroupBalanceSummaryResponse,
  GroupDetailsRecord,
  GroupMemberRecord,
  GroupSummaryOption,
  ParticipantBalanceDetailResponse,
  SettlementResponse,
  SimplifiedDebtsResponse,
} from '../types/expense';

const EXPENSES_BASE_PATH = '/expenses';
const GROUPS_BASE_PATH = '/groups';

export interface MemberProfileSummary {
  userId: string;
  fullName?: string | null;
  email?: string | null;
}

export function formatMemberFallbackLabel(userId: string): string {
  void userId;
  return 'Unknown Member';
}

export function mapGroupMembersToExpenseOptions(
  members: readonly GroupMemberRecord[],
  profilesById?: Readonly<Record<string, MemberProfileSummary>>,
): ExpenseMemberOption[] {
  const nameCounts = new Map<string, number>();
  for (const member of members) {
    const profile = profilesById?.[member.userId.toLowerCase()];
    const name = profile?.fullName?.trim();
    if (name) {
      const key = name.toLowerCase();
      nameCounts.set(key, (nameCounts.get(key) ?? 0) + 1);
    }
  }

  return members.map((member) => {
    const profile = profilesById?.[member.userId.toLowerCase()];
    const name = profile?.fullName?.trim();
    const email = profile?.email?.trim();
    const isDuplicate = name ? (nameCounts.get(name.toLowerCase()) ?? 0) > 1 : false;
    const displayName = name
      ? isDuplicate && email
        ? `${name} (${email})`
        : name
      : email || formatMemberFallbackLabel(member.userId);
    return {
      id: member.userId,
      label: displayName,
      email: email || undefined,
    };
  });
}

export const expenseApi = {
  async listByGroup(groupId: string): Promise<ExpenseResponse[]> {
    const response = await httpClient.get<ExpenseResponse[]>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}`,
    );
    return response.data;
  },

  async getById(expenseId: string): Promise<ExpenseResponse> {
    const response = await httpClient.get<ExpenseResponse>(
      `${EXPENSES_BASE_PATH}/${encodeURIComponent(expenseId)}`,
    );
    return response.data;
  },

  async create(payload: ExpenseRequest): Promise<ExpenseResponse> {
    const response = await httpClient.post<ExpenseResponse>(
      EXPENSES_BASE_PATH,
      payload,
    );
    return response.data;
  },

  async update(
    expenseId: string,
    payload: ExpenseRequest,
  ): Promise<ExpenseResponse> {
    const response = await httpClient.put<ExpenseResponse>(
      `${EXPENSES_BASE_PATH}/${encodeURIComponent(expenseId)}`,
      payload,
    );
    return response.data;
  },

  async remove(expenseId: string): Promise<void> {
    await httpClient.delete(
      `${EXPENSES_BASE_PATH}/${encodeURIComponent(expenseId)}`,
    );
  },

  async getGroupBalances(groupId: string): Promise<GroupBalanceSummaryResponse> {
    const response = await httpClient.get<GroupBalanceSummaryResponse>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}/balances`,
    );
    return response.data;
  },

  async getParticipantBalance(
    groupId: string,
    userId: string,
  ): Promise<ParticipantBalanceDetailResponse> {
    const response = await httpClient.get<ParticipantBalanceDetailResponse>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}/balances/${encodeURIComponent(userId)}`,
    );
    return response.data;
  },

  async getSimplifiedDebts(groupId: string): Promise<SimplifiedDebtsResponse> {
    const response = await httpClient.get<SimplifiedDebtsResponse>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}/simplified-debts`,
    );
    return response.data;
  },

  async recordSettlement(
    payload: CreateSettlementRequest,
    actorUserId?: string,
  ): Promise<SettlementResponse> {
    const response = await httpClient.post<SettlementResponse>(
      `${EXPENSES_BASE_PATH}/settlements`,
      payload,
      actorUserId
        ? { headers: { 'X-User-Id': actorUserId } }
        : undefined,
    );
    return response.data;
  },

  async getSettlementById(settlementId: string): Promise<SettlementResponse> {
    const response = await httpClient.get<SettlementResponse>(
      `${EXPENSES_BASE_PATH}/settlements/${encodeURIComponent(settlementId)}`,
    );
    return response.data;
  },

  async listGroupSettlements(groupId: string): Promise<SettlementResponse[]> {
    const response = await httpClient.get<SettlementResponse[]>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}/settlements`,
    );
    return response.data;
  },

  async listParticipantSettlements(
    groupId: string,
    userId: string,
  ): Promise<SettlementResponse[]> {
    const response = await httpClient.get<SettlementResponse[]>(
      `${EXPENSES_BASE_PATH}/group/${encodeURIComponent(groupId)}/settlements/user/${encodeURIComponent(userId)}`,
    );
    return response.data;
  },

  /**
   * Read-only consumption of Group Service's published contract to list the signed-in user's groups.
   */
  async listGroupsForMember(memberUserId: string): Promise<GroupSummaryOption[]> {
    const response = await httpClient.get<GroupSummaryOption[]>(
      GROUPS_BASE_PATH,
      { params: { memberUserId } },
    );
    return response.data;
  },

  /**
   * Read-only consumption of Group Service's published contract to fetch group details & members.
   */
  async getGroupDetails(groupId: string): Promise<GroupDetailsRecord> {
    const response = await httpClient.get<GroupDetailsRecord>(
      `${GROUPS_BASE_PATH}/${encodeURIComponent(groupId)}`,
    );
    return response.data;
  },
};
