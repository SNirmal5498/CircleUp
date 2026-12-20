import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi } from '../api/authApi';
import { ForgotPasswordPage } from '../pages/ForgotPasswordPage';
import { ResetPasswordPage } from '../pages/ResetPasswordPage';

vi.mock('../api/authApi', () => ({
  authApi: {
    forgotPassword: vi.fn(),
    resetPassword: vi.fn(),
  },
}));

const mockedAuthApi = vi.mocked(authApi);

describe('ForgotPasswordPage & ResetPasswordPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('validates email and shows generic confirmation on forgot password submit', async () => {
    mockedAuthApi.forgotPassword.mockResolvedValue({
      message:
        'If an eligible account exists for this email, a password reset link has been sent.',
    });

    render(
      <MemoryRouter initialEntries={['/forgot-password']}>
        <Routes>
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/login" element={<h1>Login</h1>} />
        </Routes>
      </MemoryRouter>,
    );

    fireEvent.click(screen.getByRole('button', { name: /send reset link/i }));
    expect(await screen.findByText(/please enter a valid email address/i)).toBeInTheDocument();
    expect(mockedAuthApi.forgotPassword).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/email address/i), {
      target: { value: 'member@circleup.test' },
    });
    fireEvent.click(screen.getByRole('button', { name: /send reset link/i }));

    await waitFor(() => {
      expect(mockedAuthApi.forgotPassword).toHaveBeenCalledWith('member@circleup.test');
    });
    expect(
      await screen.findByText(/if an eligible account exists for this email/i),
    ).toBeInTheDocument();
  });

  it('resets password with valid token and shows link back to sign in', async () => {
    mockedAuthApi.resetPassword.mockResolvedValue({
      message: 'Password has been reset successfully. Please sign in with your new password.',
    });

    render(
      <MemoryRouter initialEntries={['/reset-password?token=valid-reset-tok']}>
        <Routes>
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/login" element={<h1>Login</h1>} />
        </Routes>
      </MemoryRouter>,
    );

    fireEvent.change(screen.getByLabelText(/^new password$/i), {
      target: { value: 'NewStrongPass123!' },
    });
    fireEvent.change(screen.getByLabelText(/confirm new password/i), {
      target: { value: 'Mismatch123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: /reset password/i }));
    expect(await screen.findByText(/passwords do not match/i)).toBeInTheDocument();
    expect(mockedAuthApi.resetPassword).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/confirm new password/i), {
      target: { value: 'NewStrongPass123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: /reset password/i }));

    await waitFor(() => {
      expect(mockedAuthApi.resetPassword).toHaveBeenCalledWith(
        'valid-reset-tok',
        'NewStrongPass123!',
      );
    });
    expect(await screen.findByText(/password has been reset successfully/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /continue to sign in/i })).toHaveAttribute(
      'href',
      '/login',
    );
  });

  it('handles missing token and invalid/expired reset token cleanly without exposing token', async () => {
    const { unmount } = render(
      <MemoryRouter initialEntries={['/reset-password']}>
        <Routes>
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/forgot-password" element={<h1>Forgot</h1>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(screen.getByText(/reset link required/i)).toBeInTheDocument();
    unmount();

    mockedAuthApi.resetPassword.mockRejectedValue(new Error('Token expired'));
    render(
      <MemoryRouter initialEntries={['/reset-password?token=secret-bad-token']}>
        <Routes>
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/forgot-password" element={<h1>Forgot</h1>} />
        </Routes>
      </MemoryRouter>,
    );
    fireEvent.change(screen.getByLabelText(/^new password$/i), {
      target: { value: 'NewStrongPass123!' },
    });
    fireEvent.change(screen.getByLabelText(/confirm new password/i), {
      target: { value: 'NewStrongPass123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: /reset password/i }));

    expect(await screen.findByText(/reset failed/i)).toBeInTheDocument();
    expect(screen.queryByText('secret-bad-token')).not.toBeInTheDocument();
  });
});
