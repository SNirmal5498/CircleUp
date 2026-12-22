import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiClientError } from '../../../shared/api/apiError';
import { httpClient } from '../../../shared/api/httpClient';
import { ProfilePage } from '../ProfilePage';
import type { UserProfile } from '../types';

vi.mock('../../../shared/api/httpClient', () => ({
  httpClient: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
  },
}));

const mockedGet = vi.mocked(httpClient.get);
const mockedPost = vi.mocked(httpClient.post);
const mockedPut = vi.mocked(httpClient.put);

function sampleProfile(overrides: Partial<UserProfile> = {}): UserProfile {
  return {
    userId: '11111111-1111-1111-1111-111111111111',
    fullName: 'Alice Example',
    email: 'alice@example.com',
    bio: 'Hello from the profile feature.',
    profileImage: 'https://example.com/alice.png',
    ...overrides,
  };
}

function resolvedWith(data: UserProfile): AxiosResponse<UserProfile> {
  return { data } as AxiosResponse<UserProfile>;
}

describe('ProfilePage', () => {
  beforeEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
    mockedPut.mockReset();
  });

  it('loads and displays the authenticated profile via GET /users/me', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    expect(mockedGet).toHaveBeenCalledWith(
      '/users/me',
      expect.objectContaining({ timeout: 10_000 }),
    );

    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
    expect(screen.getByText('Hello from the profile feature.')).toBeInTheDocument();
    expect(screen.getByAltText("Alice Example's profile")).toHaveAttribute(
      'src',
      'https://example.com/alice.png',
    );
  });

  it('does not render an img element for unsafe profileImage URLs', async () => {
    mockedGet.mockResolvedValueOnce(
      resolvedWith(sampleProfile({ profileImage: 'javascript:alert(1)' })),
    );

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    await screen.findByRole('heading', { name: 'Alice Example' });
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });

  it('matches UUIDs case-insensitively between Auth userId and backend profile', async () => {
    mockedGet.mockResolvedValueOnce(
      resolvedWith(sampleProfile({ userId: '11111111-aaaa-bbbb-cccc-222222222222' })),
    );

    render(<ProfilePage userId="11111111-AAAA-BBBB-CCCC-222222222222" />);

    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
  });

  it('shows a danger notice with retry button when loading fails', async () => {
    mockedGet
      .mockRejectedValueOnce(new Error('Unable to reach the server.'))
      .mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText('Unable to reach the server.')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
  });

  it('shows a session-expired message on HTTP 401', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 401,
        code: 'TOKEN_REVOKED',
        message: 'Token has been revoked.',
        details: [],
      }),
    );

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText(/session has expired or is invalid/i)).toBeInTheDocument();
  });

  it('shows a temporary unavailability message on HTTP 503', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 503,
        code: 'AUTH_REVOCATION_UNAVAILABLE',
        message: 'Unavailable',
        details: [],
      }),
    );

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText(/temporarily unavailable/i)).toBeInTheDocument();
  });

  it('saves changes through the update API and shows the refreshed profile', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));
    mockedPut.mockResolvedValueOnce(resolvedWith(sampleProfile({ fullName: 'Alice Updated' })));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));

    const nameInput = screen.getByLabelText('Full name');
    fireEvent.change(nameInput, { target: { value: 'Alice Updated' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() => {
      expect(mockedPut).toHaveBeenCalledWith(
        '/users/11111111-1111-1111-1111-111111111111',
        { fullName: 'Alice Updated' },
        { timeout: 10_000 },
      );
    });

    expect(await screen.findByRole('heading', { name: 'Alice Updated' })).toBeInTheDocument();
    expect(screen.getByText('Profile saved')).toBeInTheDocument();
  });

  it('disables Save changes until a profile field is edited', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));
    const saveButton = screen.getByRole('button', { name: 'Save changes' });
    expect(saveButton).toBeDisabled();
    expect(mockedPut).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: 'Alice Updated' } });
    expect(saveButton).toBeEnabled();

    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: 'Alice Example' } });
    expect(saveButton).toBeDisabled();
  });

  it('shows a forbidden message when saving returns HTTP 403', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));
    mockedPut.mockRejectedValueOnce(
      new ApiClientError({
        status: 403,
        code: 'FORBIDDEN',
        message: 'Forbidden',
        details: [],
      }),
    );

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));
    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: 'New Name' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText(/do not have permission/i)).toBeInTheDocument();
  });

  it('blocks submit with inline alerts for blank or overlong fields', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));

    fireEvent.change(screen.getByLabelText('Full name'), { target: { value: '   ' } });
    fireEvent.change(screen.getByLabelText('Bio'), { target: { value: 'b'.repeat(256) } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    const alerts = await screen.findAllByRole('alert');
    expect(alerts[0]).toHaveTextContent('fullName must not be blank');
    expect(alerts[1]).toHaveTextContent('bio must be at most 255 characters');
    expect(mockedPut).not.toHaveBeenCalled();
  });

  it('initializes a missing profile via POST /users without sending client userId', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found',
        details: [],
      }),
    );
    mockedPost.mockResolvedValueOnce(
      resolvedWith(
        sampleProfile({
          fullName: 'alice example',
          email: 'alice.example@circleup.test',
        }),
      ),
    );

    render(
      <ProfilePage
        userId="11111111-1111-1111-1111-111111111111"
        fallbackEmail="alice.example@circleup.test"
      />,
    );

    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith(
        '/users',
        {
          fullName: 'alice example',
          email: 'alice.example@circleup.test',
        },
        expect.objectContaining({ timeout: 10_000 }),
      );
    });

    expect(await screen.findByRole('heading', { name: 'alice example' })).toBeInTheDocument();
    expect(screen.getByText('Profile created')).toBeInTheDocument();
  });

  it('shows an error when POST returns a mismatched userId', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found',
        details: [],
      }),
    );
    mockedPost.mockResolvedValueOnce(
      resolvedWith(sampleProfile({ userId: 'different-random-uuid' })),
    );

    render(
      <ProfilePage
        userId="11111111-1111-1111-1111-111111111111"
        fallbackEmail="alice@circleup.test"
      />,
    );

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(
      screen.getByText(/did not preserve the authenticated user ID/i),
    ).toBeInTheDocument();
  });

  it('retries GET /users/me when POST returns 409 conflict and renders the profile', async () => {
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found',
          details: [],
        }),
      )
      .mockResolvedValueOnce(resolvedWith(sampleProfile()));
    mockedPost.mockRejectedValueOnce(
      new ApiClientError({
        status: 409,
        code: 'EMAIL_ALREADY_IN_USE',
        message: 'Email already in use',
        details: [],
      }),
    );

    render(
      <ProfilePage
        userId="11111111-1111-1111-1111-111111111111"
        fallbackEmail="alice@example.com"
      />,
    );

    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
  });

  it('clears loading state and displays an error message on request timeout', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 0,
        code: 'TIMEOUT',
        message: 'The request timed out. Please try again.',
        details: [],
      }),
    );

    render(
      <ProfilePage
        userId="11111111-1111-1111-1111-111111111111"
        fallbackEmail="alice@example.com"
      />,
    );

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText('The request timed out. Please try again.')).toBeInTheDocument();
  });

  it('clears loading with a visible error when the profile request never settles', async () => {
    vi.useFakeTimers();
    try {
      mockedGet.mockImplementationOnce(() => new Promise(() => {}));

      render(
        <ProfilePage
          userId="11111111-1111-1111-1111-111111111111"
          fallbackEmail="alice@example.com"
        />,
      );
      expect(screen.getByText('Loading profile')).toBeInTheDocument();

      await act(async () => {
        await vi.advanceTimersByTimeAsync(10_050);
      });

      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
      expect(
        screen.getByText('Profile request timed out. Please refresh or try again.'),
      ).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  it('explains when POST returns 409 and retry GET returns 404', async () => {
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found',
          details: [],
        }),
      )
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found',
          details: [],
        }),
      );
    mockedPost.mockRejectedValueOnce(
      new ApiClientError({
        status: 409,
        code: 'EMAIL_ALREADY_IN_USE',
        message: 'Email already in use.',
        details: [],
      }),
    );

    render(
      <ProfilePage
        userId="11111111-1111-1111-1111-111111111111"
        fallbackEmail="alice@example.com"
      />,
    );

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText(/different user ID/i)).toBeInTheDocument();
  });

  it('asks user to sign in again when profile is 404 and fallbackEmail is missing', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found',
        details: [],
      }),
    );

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText(/sign out and sign in again/i)).toBeInTheDocument();
  });

  it('handles React StrictMode double-mount during 404 initialization', async () => {
    const { StrictMode } = await import('react');
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found',
          details: [],
        }),
      )
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found',
          details: [],
        }),
      );
    mockedPost.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(
      <StrictMode>
        <ProfilePage
          userId="11111111-1111-1111-1111-111111111111"
          fallbackEmail="alice@example.com"
        />
      </StrictMode>,
    );

    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
  });

  it('keeps Change Password hidden by default, opens on click, and closes on Cancel', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="11111111-1111-1111-1111-111111111111" />);

    expect(await screen.findByRole('heading', { name: 'Alice Example' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Change Password' })).not.toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByRole('heading', { name: 'Change Password' })).toBeInTheDocument();
    expect(screen.getByLabelText('Current password')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByRole('heading', { name: 'Change Password' })).not.toBeInTheDocument();
  });
});
