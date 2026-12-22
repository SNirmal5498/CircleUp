import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { authApi } from '../../auth/api/authApi';
import { EmailVerificationNotice } from '../components/EmailVerificationNotice';

vi.mock('../../auth/api/authApi', () => ({
  authApi: {
    getCurrentUser: vi.fn(),
    resendVerification: vi.fn(),
  },
}));

const mockedAuthApi = vi.mocked(authApi);

describe('EmailVerificationNotice', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('shows unverified reminder and resends verification email with cooldown', async () => {
    mockedAuthApi.getCurrentUser.mockResolvedValue({
      id: 'u-1',
      roles: ['ROLE_USER'],
      emailVerified: false,
    });
    mockedAuthApi.resendVerification.mockResolvedValue({
      message: 'Verification link sent.',
    });

    render(<EmailVerificationNotice email="member@example.com" />);

    expect(
      await screen.findByText(
        'Your email is not verified. Please verify your email to secure your account.',
      ),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Resend Verification Email' }));

    await waitFor(() => {
      expect(mockedAuthApi.resendVerification).toHaveBeenCalledWith('member@example.com');
    });
    expect(await screen.findByText('Verification link sent.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Resend in \d+s/i })).toBeDisabled();
  });

  it('shows Email Verified status when account email is verified', async () => {
    mockedAuthApi.getCurrentUser.mockResolvedValue({
      id: 'u-1',
      roles: ['ROLE_USER'],
      emailVerified: true,
    });

    render(<EmailVerificationNotice email="member@example.com" />);

    expect(await screen.findByText('Email Verified')).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Resend Verification Email' }),
    ).not.toBeInTheDocument();
  });
});
