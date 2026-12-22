import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthContext } from '../../../app/providers/authContext';
import { ApiClientError } from '../../../shared/api/apiError';
import { authApi } from '../../auth/api/authApi';
import { ChangePasswordCard } from '../components/ChangePasswordCard';

describe('ChangePasswordCard', () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it('validates password confirmation and submits to POST /api/auth/change-password', async () => {
    const clearSession = vi.fn();
    const changeSpy = vi
      .spyOn(authApi, 'changePassword')
      .mockResolvedValue({ message: 'Password changed successfully. Please sign in again.' });

    const mockAuth = {
      status: 'authenticated' as const,
      isAuthenticated: true,
      user: { id: 'u-1', email: 'u@example.com', roles: ['ROLE_USER'] },
      accessToken: 'tok',
      hasRole: () => false,
      login: vi.fn(),
      register: vi.fn(),
      logout: vi.fn(),
      refreshSession: vi.fn(),
      setSession: vi.fn(),
      clearSession,
    };

    render(
      <AuthContext.Provider value={mockAuth}>
        <ChangePasswordCard />
      </AuthContext.Provider>,
    );

    fireEvent.change(screen.getByLabelText('Current password'), { target: { value: 'OldPass123!' } });
    fireEvent.change(screen.getByLabelText('New password'), { target: { value: 'NewPass456!' } });
    fireEvent.change(screen.getByLabelText('Confirm new password'), { target: { value: 'Mismatch!' } });
    fireEvent.click(screen.getByRole('button', { name: 'Update Password' }));

    expect(await screen.findByText(/do not match/i)).toBeInTheDocument();
    expect(changeSpy).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText('Confirm new password'), { target: { value: 'NewPass456!' } });
    fireEvent.click(screen.getByRole('button', { name: 'Update Password' }));

    await waitFor(() => {
      expect(changeSpy).toHaveBeenCalledWith('OldPass123!', 'NewPass456!');
      expect(clearSession).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByText(/Password changed successfully/i)).toBeInTheDocument();
  });

  it('displays backend error message when change-password fails with 401', async () => {
    vi.spyOn(authApi, 'changePassword').mockRejectedValue(
      new ApiClientError({
        status: 401,
        code: 'INVALID_CREDENTIALS',
        message: 'Current password is incorrect.',
      }),
    );

    render(<ChangePasswordCard />);

    fireEvent.change(screen.getByLabelText('Current password'), { target: { value: 'WrongPass!' } });
    fireEvent.change(screen.getByLabelText('New password'), { target: { value: 'NewPass456!' } });
    fireEvent.change(screen.getByLabelText('Confirm new password'), { target: { value: 'NewPass456!' } });
    fireEvent.click(screen.getByRole('button', { name: 'Update Password' }));

    expect(await screen.findByText('Current password is incorrect.')).toBeInTheDocument();
  });
});
