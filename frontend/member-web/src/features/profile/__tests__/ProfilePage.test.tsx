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
    userId: 'user-1',
    fullName: 'Alice Example',
    email: 'alice@example.com',
    bio: 'Hello from the profile feature.',
    profileImage: 'alice.png',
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

  it('loads and displays the profile after the GET resolves', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="user-1" />);

    expect(mockedGet).toHaveBeenCalledWith(
      '/users/user-1',
      expect.objectContaining({ timeout: 10_000 }),
    );

    expect(await screen.findByText('Alice Example')).toBeInTheDocument();
    expect(screen.getByText('alice@example.com')).toBeInTheDocument();
    expect(screen.getByText('Hello from the profile feature.')).toBeInTheDocument();
  });

  it('shows a danger notice when loading fails', async () => {
    mockedGet.mockRejectedValueOnce(new Error('Unable to reach the server.'));

    render(<ProfilePage userId="user-1" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText('Unable to reach the server.')).toBeInTheDocument();
  });

  it('saves changes through the update API and shows the refreshed profile', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));
    mockedPut.mockResolvedValueOnce(resolvedWith(sampleProfile({ fullName: 'Alice Updated' })));

    render(<ProfilePage userId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));

    const nameInput = screen.getByLabelText('Full name');
    fireEvent.change(nameInput, { target: { value: 'Alice Updated' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() => {
      expect(mockedPut).toHaveBeenCalledWith(
        '/users/user-1',
        expect.objectContaining({ fullName: 'Alice Updated' }),
        { timeout: 10_000 },
      );
    });

    expect(await screen.findByText('Alice Updated')).toBeInTheDocument();
    expect(screen.getByText('Profile saved')).toBeInTheDocument();
  });

  it('blocks submit with an inline message when validation fails', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="user-1" />);

    fireEvent.click(await screen.findByRole('button', { name: 'Edit profile' }));

    const nameInput = screen.getByLabelText('Full name');
    fireEvent.change(nameInput, { target: { value: '   ' } });
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(
      await screen.findByRole('alert'),
    ).toHaveTextContent('fullName must not be blank');
    expect(mockedPut).not.toHaveBeenCalled();
  });

  it('initializes a missing profile when GET returns 404 and fallbackEmail is provided', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found: user-1',
        details: [],
      }),
    );
    mockedPost.mockResolvedValueOnce(
      resolvedWith(sampleProfile({ fullName: 'alice example', email: 'alice.example@circleup.test' })),
    );

    render(<ProfilePage userId="user-1" fallbackEmail="alice.example@circleup.test" />);

    await waitFor(() => {
      expect(mockedPost).toHaveBeenCalledWith(
        '/users',
        {
          userId: 'user-1',
          fullName: 'alice example',
          email: 'alice.example@circleup.test',
        },
        expect.objectContaining({ timeout: 10_000 }),
      );
    });

    expect(await screen.findByText('alice example')).toBeInTheDocument();
    expect(screen.getByText('Profile created')).toBeInTheDocument();
  });

  it('shows an error instead of infinite loading when POST returns a mismatched userId', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found: user-1',
        details: [],
      }),
    );
    mockedPost.mockResolvedValueOnce(
      resolvedWith(sampleProfile({ userId: 'different-random-uuid' })),
    );

    render(<ProfilePage userId="user-1" fallbackEmail="alice@circleup.test" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(
      screen.getByText(/did not preserve the authenticated user ID/i),
    ).toBeInTheDocument();
  });

  it('retries GET when POST returns 409 conflict and renders the profile', async () => {
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found: user-1',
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

    render(<ProfilePage userId="user-1" fallbackEmail="alice@example.com" />);

    expect(await screen.findByText('Alice Example')).toBeInTheDocument();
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

    render(<ProfilePage userId="user-1" fallbackEmail="alice@example.com" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText('The request timed out. Please try again.')).toBeInTheDocument();
  });

  it('clears loading with a visible error when the profile request never settles', async () => {
    vi.useFakeTimers();
    try {
      mockedGet.mockImplementationOnce(() => new Promise(() => {}));

      render(<ProfilePage userId="user-1" fallbackEmail="alice@example.com" />);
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

  it('explains when POST returns 409 and retry GET returns 404 (stale mismatched email row)', async () => {
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found: user-1',
          details: [],
        }),
      )
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found: user-1',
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

    render(<ProfilePage userId="user-1" fallbackEmail="alice@example.com" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(
      screen.getByText(/different user ID/i),
    ).toBeInTheDocument();
  });

  it('asks user to sign in again when profile is 404 and fallbackEmail is missing', async () => {
    mockedGet.mockRejectedValueOnce(
      new ApiClientError({
        status: 404,
        code: 'USER_NOT_FOUND',
        message: 'User not found: user-1',
        details: [],
      }),
    );

    render(<ProfilePage userId="user-1" />);

    await waitFor(() => {
      expect(screen.getByRole('status')).toHaveTextContent('Profile unavailable');
    });
    expect(screen.getByText(/sign out and sign in again/i)).toBeInTheDocument();
  });

  it('handles React StrictMode double-mount during 404 initialization without getting stuck', async () => {
    const { StrictMode } = await import('react');
    mockedGet
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found: user-1',
          details: [],
        }),
      )
      .mockRejectedValueOnce(
        new ApiClientError({
          status: 404,
          code: 'USER_NOT_FOUND',
          message: 'User not found: user-1',
          details: [],
        }),
      );
    mockedPost.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(
      <StrictMode>
        <ProfilePage userId="user-1" fallbackEmail="alice@example.com" />
      </StrictMode>,
    );

    expect(await screen.findByText('Alice Example')).toBeInTheDocument();
  });
});
