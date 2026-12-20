import { StrictMode } from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi } from '../api/authApi';
import { VerifyEmailPage } from '../pages/VerifyEmailPage';

vi.mock('../api/authApi', () => ({
  authApi: {
    verifyEmail: vi.fn(),
    resendVerification: vi.fn(),
  },
}));

const mockedAuthApi = vi.mocked(authApi);

function renderVerify(initialEntry: string) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <Routes>
        <Route path="/verify-email" element={<VerifyEmailPage />} />
        <Route path="/login" element={<h1>Sign In Page</h1>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('VerifyEmailPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('verifies token from query parameter and shows login link on success', async () => {
    mockedAuthApi.verifyEmail.mockResolvedValue({
      message: 'Email verified successfully.',
    });

    renderVerify('/verify-email?token=valid-token-value');

    await waitFor(() => {
      expect(mockedAuthApi.verifyEmail).toHaveBeenCalledTimes(1);
    });
    expect(mockedAuthApi.verifyEmail).toHaveBeenCalledWith('valid-token-value');
    expect(await screen.findByText(/email verified successfully/i)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /continue to sign in/i })).toHaveAttribute(
      'href',
      '/login',
    );
  });

  it('shows failure message and supports resending verification email on invalid token', async () => {
    mockedAuthApi.verifyEmail.mockRejectedValue(new Error('Invalid or expired token'));
    mockedAuthApi.resendVerification.mockResolvedValue({
      message: 'If an unverified account exists for this email, a verification link has been sent.',
    });

    renderVerify('/verify-email?token=expired-token');

    expect(await screen.findByText(/verification failed/i)).toBeInTheDocument();
    expect(screen.queryByText('expired-token')).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText(/email address/i), {
      target: { value: 'member@circleup.test' },
    });
    fireEvent.click(screen.getByRole('button', { name: /resend verification email/i }));

    await waitFor(() => {
      expect(mockedAuthApi.resendVerification).toHaveBeenCalledWith('member@circleup.test');
    });
    expect(
      await screen.findByText(/if an unverified account exists for this email/i),
    ).toBeInTheDocument();
  });

  it('prompts for resend when no token query param is provided', () => {
    renderVerify('/verify-email');

    expect(screen.getByText(/verification link required/i)).toBeInTheDocument();
    expect(mockedAuthApi.verifyEmail).not.toHaveBeenCalled();
  });

  it('completes verification inside React StrictMode without getting stuck or double-submitting', async () => {
    mockedAuthApi.verifyEmail.mockResolvedValue({
      message: 'Email verified successfully.',
    });

    render(
      <StrictMode>
        <MemoryRouter initialEntries={['/verify-email?token=strict-mode-token']}>
          <Routes>
            <Route path="/verify-email" element={<VerifyEmailPage />} />
            <Route path="/login" element={<h1>Sign In Page</h1>} />
          </Routes>
        </MemoryRouter>
      </StrictMode>,
    );

    expect(await screen.findByText(/email verified successfully/i)).toBeInTheDocument();
    expect(mockedAuthApi.verifyEmail).toHaveBeenCalledTimes(1);
    expect(mockedAuthApi.verifyEmail).toHaveBeenCalledWith('strict-mode-token');
  });
});
