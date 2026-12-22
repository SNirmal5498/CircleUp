import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import type { AxiosAdapter } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../../../app/providers/AuthProvider';
import { AppRoutes } from '../../../app/routes';
import { ApiClientError } from '../../../shared/api/apiError';
import { httpClient } from '../../../shared/api/httpClient';
import { tokenStorage } from '../../../shared/auth/tokenStorage';
import { authApi } from '../api/authApi';
import * as roleRouting from '../utils/roleRouting';

vi.mock('../api/authApi', () => ({
  authApi: {
    login: vi.fn(),
    register: vi.fn(),
    refresh: vi.fn(),
    logout: vi.fn(),
    getCurrentUser: vi.fn(),
  },
}));

const mockedAuthApi = vi.mocked(authApi);

function renderApp(initialEntries: string[], initialSession?: { accessToken: string; user: { id: string; email: string; roles: string[] } }) {
  return render(
    <MemoryRouter initialEntries={initialEntries}>
      <AuthProvider initialSession={initialSession}>
        <AppRoutes />
      </AuthProvider>
    </MemoryRouter>,
  );
}

describe('Member Web auth flows', () => {
  const originalAdapter = httpClient.defaults.adapter;

  beforeEach(() => {
    vi.clearAllMocks();
    tokenStorage.clearAccessToken();
    mockedAuthApi.refresh.mockRejectedValue(new ApiClientError({ status: 401, code: 'INVALID_REFRESH_TOKEN', message: 'Expired' }));
    mockedAuthApi.logout.mockResolvedValue(undefined);
  });

  afterEach(() => {
    httpClient.defaults.adapter = originalAdapter;
  });

  it('redirects unauthenticated /workspace access to /login and returns after sign in', async () => {
    mockedAuthApi.login.mockResolvedValue({
      accessToken: 'jwt-abc',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: {
        id: 'u-1',
        email: 'member@circleup.test',
        roles: ['ROLE_USER'],
      },
    });

    renderApp(['/workspace']);

    expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();

    const passwordInput = screen.getByLabelText('Password');
    expect(passwordInput).toHaveAttribute('type', 'password');
    fireEvent.click(screen.getByRole('button', { name: 'Show password' }));
    expect(passwordInput).toHaveAttribute('type', 'text');

    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'member@circleup.test' },
    });
    fireEvent.change(passwordInput, {
      target: { value: 'Password123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign In' }));

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Member Workspace' })).toBeInTheDocument();
    });
    expect(mockedAuthApi.login).toHaveBeenCalledWith({
      email: 'member@circleup.test',
      password: 'Password123!',
    });
    expect(tokenStorage.getAccessToken()).toBe('jwt-abc');
    expect(screen.getByRole('button', { name: 'Account menu' })).toBeInTheDocument();
  });

  it('shows rate-limit error with Retry-After and correlation ID on login 429', async () => {
    mockedAuthApi.login.mockRejectedValue(
      new ApiClientError({
        status: 429,
        code: 'RATE_LIMIT_EXCEEDED',
        message: 'Too many login attempts.',
        retryAfterSeconds: 60,
        correlationId: 'corr-login-429',
      }),
    );

    renderApp(['/login']);

    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'member@circleup.test' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'WrongPassword' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Too many attempts');
    expect(screen.getByRole('alert')).toHaveTextContent('1 minute');
    expect(screen.getByText('Reference ID: corr-login-429')).toBeInTheDocument();
  });

  it('validates registration form and surfaces duplicate email 409', async () => {
    mockedAuthApi.register.mockRejectedValue(
      new ApiClientError({
        status: 409,
        code: 'DUPLICATE_EMAIL',
        message: 'An account with this email already exists.',
      }),
    );

    renderApp(['/register']);

    fireEvent.change(screen.getByLabelText('Full name'), {
      target: { value: 'Taken User' },
    });
    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'taken@circleup.test' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'Password123!' },
    });
    fireEvent.change(screen.getByLabelText('Confirm password'), {
      target: { value: 'Mismatch123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Create Account' }));

    expect(screen.getByText('Passwords do not match.')).toBeInTheDocument();
    expect(mockedAuthApi.register).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText('Confirm password'), {
      target: { value: 'Password123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Create Account' }));

    expect(await screen.findByText('Account already exists')).toBeInTheDocument();
    expect(screen.getAllByText('An account with this email already exists.').length).toBeGreaterThanOrEqual(1);
  });

  it('registers a valid user and signs them into /dashboard', async () => {
    mockedAuthApi.register.mockResolvedValue({
      accessToken: 'jwt-reg',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: {
        id: 'u-2',
        email: 'new@circleup.test',
        roles: ['ROLE_USER'],
      },
    });

    renderApp(['/register']);

    fireEvent.change(screen.getByLabelText('Full name'), {
      target: { value: 'New Member' },
    });
    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'new@circleup.test' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'StrongPass123!' },
    });
    fireEvent.change(screen.getByLabelText('Confirm password'), {
      target: { value: 'StrongPass123!' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Create Account' }));

    await waitFor(() => {
      expect(mockedAuthApi.register).toHaveBeenCalledWith({
        fullName: 'New Member',
        email: 'new@circleup.test',
        password: 'StrongPass123!',
      });
    });
    expect(tokenStorage.getAccessToken()).toBe('jwt-reg');
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /welcome back/i })).toBeInTheDocument();
    });
  });

  it('redirects ROLE_ADMIN login on Member Web to Admin Portal instead of Member Dashboard', async () => {
    const redirectSpy = vi
      .spyOn(roleRouting, 'redirectToAdminPortal')
      .mockImplementation(() => undefined);

    mockedAuthApi.login.mockResolvedValue({
      accessToken: 'admin-jwt',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: {
        id: 'admin-1',
        email: 'admin@circleup.test',
        roles: ['ROLE_ADMIN'],
      },
    });

    renderApp(['/login']);

    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'admin@circleup.test' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'AdminStrongPass!2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign In' }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith(roleRouting.ADMIN_PORTAL_URL);
    });
    expect(screen.queryByRole('heading', { name: 'My Groups' })).not.toBeInTheDocument();
    redirectSpy.mockRestore();
  });

  it('honors safe ?next=/dashboard query param for ROLE_ADMIN login from Admin Portal', async () => {
    const redirectSpy = vi
      .spyOn(roleRouting, 'redirectToAdminPortal')
      .mockImplementation(() => undefined);

    mockedAuthApi.login.mockResolvedValue({
      accessToken: 'admin-jwt',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: {
        id: 'admin-1',
        email: 'admin@circleup.test',
        roles: ['ROLE_ADMIN'],
      },
    });

    renderApp(['/login?next=/dashboard']);

    fireEvent.change(screen.getByLabelText('Email address'), {
      target: { value: 'admin@circleup.test' },
    });
    fireEvent.change(screen.getByLabelText('Password'), {
      target: { value: 'AdminStrongPass!2026' },
    });
    fireEvent.click(screen.getByRole('button', { name: 'Sign In' }));

    await waitFor(() => {
      expect(redirectSpy).toHaveBeenCalledWith('http://localhost:5174/dashboard');
    });
    redirectSpy.mockRestore();
  });

  it('clears AuthProvider state when protected httpClient request returns 401', async () => {
    const adapter: AxiosAdapter = async (config) => {
      throw {
        isAxiosError: true,
        config,
        message: 'Unauthorized',
        response: {
          status: 401,
          statusText: 'Unauthorized',
          headers: {},
          config,
          data: { status: 401, code: 'TOKEN_EXPIRED', message: 'Token expired.' },
        },
      };
    };
    httpClient.defaults.adapter = adapter;

    renderApp(['/workspace'], {
      accessToken: 'expired-jwt',
      user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    });

    expect(screen.getByRole('heading', { name: 'Member Workspace' })).toBeInTheDocument();

    await act(async () => {
      await expect(httpClient.get('/protected-resource')).rejects.toMatchObject({ status: 401 });
    });

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    });
    expect(tokenStorage.getAccessToken()).toBeNull();
  });

  it('signs out from topbar and returns to /login', async () => {
    renderApp(['/workspace'], {
      accessToken: 'active-jwt',
      user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    });

    fireEvent.click(screen.getByRole('button', { name: 'Account menu' }));
    const signOutButtons = screen.getAllByRole('menuitem', { name: 'Sign Out' });
    expect(signOutButtons).toHaveLength(1);
    fireEvent.click(signOutButtons[0]);

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Sign in to CircleUp' })).toBeInTheDocument();
    });
    expect(tokenStorage.getAccessToken()).toBeNull();
  });

  it('restores session on reload via bootstrapSession refresh', async () => {
    mockedAuthApi.refresh.mockResolvedValue({
      accessToken: 'restored-jwt',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: { id: 'u-1', email: 'restored@circleup.test', roles: ['ROLE_USER'] },
    });

    render(
      <MemoryRouter initialEntries={['/workspace']}>
        <AuthProvider bootstrapSession>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { name: 'Member Workspace' })).toBeInTheDocument();
    });
    expect(tokenStorage.getAccessToken()).toBe('restored-jwt');
    expect(mockedAuthApi.refresh).toHaveBeenCalledTimes(1);
  });

  it('refreshes expired access token on 401 and retries the original request once', async () => {
    let calls = 0;
    const adapter: AxiosAdapter = async (config) => {
      if (config.url === '/protected-retry') {
        calls += 1;
        if (calls === 1) {
          throw {
            isAxiosError: true,
            config,
            message: 'Unauthorized',
            response: {
              status: 401,
              statusText: 'Unauthorized',
              headers: {},
              config,
              data: { status: 401, code: 'TOKEN_EXPIRED', message: 'Expired.' },
            },
          };
        }
      }
      return {
        data: { ok: true },
        status: 200,
        statusText: 'OK',
        headers: {},
        config,
      };
    };
    httpClient.defaults.adapter = adapter;

    mockedAuthApi.refresh.mockResolvedValue({
      accessToken: 'fresh-jwt',
      tokenType: 'Bearer',
      expiresInSeconds: 900,
      user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    });

    renderApp(['/workspace'], {
      accessToken: 'expired-jwt',
      user: { id: 'u-1', email: 'member@circleup.test', roles: ['ROLE_USER'] },
    });

    let resData: unknown;
    await act(async () => {
      const response = await httpClient.get('/protected-retry');
      resData = response.data;
    });

    expect(resData).toEqual({ ok: true });
    expect(calls).toBe(2);
    expect(tokenStorage.getAccessToken()).toBe('fresh-jwt');
    expect(mockedAuthApi.refresh).toHaveBeenCalledTimes(1);
  });
});
