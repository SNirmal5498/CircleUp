import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosResponse } from 'axios';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { httpClient } from '../../../shared/api/httpClient';
import { ProfilePage } from '../ProfilePage';
import type { UserProfile } from '../types';

vi.mock('../../../shared/api/httpClient', () => ({
  httpClient: {
    get: vi.fn(),
    put: vi.fn(),
  },
}));

const mockedGet = vi.mocked(httpClient.get);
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
    mockedPut.mockReset();
  });

  it('loads and displays the profile after the GET resolves', async () => {
    mockedGet.mockResolvedValueOnce(resolvedWith(sampleProfile()));

    render(<ProfilePage userId="user-1" />);

    expect(mockedGet).toHaveBeenCalledWith('/users/user-1');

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
});
