import { httpClient } from '../../../shared/api/httpClient';
import type { ExpenseRequest, ExpenseResponse } from '../types/expense';

const EXPENSES_BASE_PATH = '/expenses';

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
};
