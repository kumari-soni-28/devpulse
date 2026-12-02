import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import ProtectedRoute from '../components/common/ProtectedRoute';
import LoginPage from '../pages/LoginPage';
import RegisterPage from '../pages/RegisterPage';
import { authApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    authApi: {
      login: vi.fn(),
      register: vi.fn(),
    },
    userApi: {
      ...actual.userApi,
      getMe: vi.fn(),
    },
  };
});

function renderWithProviders(initialEntry = '/login') {
  return render(
    <ToastProvider>
      <AuthProvider>
        <MemoryRouter initialEntries={[initialEntry]}>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />
            <Route
              path="/dashboard"
              element={
                <ProtectedRoute>
                  <div>Private Dashboard</div>
                </ProtectedRoute>
              }
            />
          </Routes>
        </MemoryRouter>
      </AuthProvider>
    </ToastProvider>
  );
}

describe('Authentication & Protected Routes', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
  });

  it('redirects unauthenticated users from protected routes to /login', async () => {
    renderWithProviders('/dashboard');
    await waitFor(() => {
      expect(screen.getByText('Sign in to DevPulse')).toBeInTheDocument();
    });
  });

  it('logs in user, persists JWT, and navigates to dashboard', async () => {
    const user = userEvent.setup();
    authApi.login.mockResolvedValue({
      accessToken: 'jwt-token-123',
      tokenType: 'Bearer',
      expiresInMs: 86400000,
      user: { id: 1, username: 'alice.dev', fullName: 'Alice', roles: ['PROJECT_MANAGER'] },
    });
    userApi.getMe.mockResolvedValue({
      id: 1,
      username: 'alice.dev',
      fullName: 'Alice',
      roles: ['PROJECT_MANAGER'],
    });

    renderWithProviders('/login');
    await user.type(screen.getByPlaceholderText('alice@devpulse.io'), 'alice@devpulse.io');
    await user.type(screen.getByPlaceholderText('••••••••'), 'StrongPass123!');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => {
      expect(authApi.login).toHaveBeenCalledWith({
        identifier: 'alice@devpulse.io',
        password: 'StrongPass123!',
      });
      expect(localStorage.getItem('devpulse_token')).toBe('jwt-token-123');
      expect(screen.getByText('Private Dashboard')).toBeInTheDocument();
    });
  });

  it('displays API error message on failed login', async () => {
    const user = userEvent.setup();
    authApi.login.mockRejectedValue({
      response: { data: { message: 'Invalid username/email or password' } },
    });

    renderWithProviders('/login');
    await user.type(screen.getByPlaceholderText('alice@devpulse.io'), 'wrong@devpulse.io');
    await user.type(screen.getByPlaceholderText('••••••••'), 'badpass');
    await user.click(screen.getByRole('button', { name: /sign in/i }));

    await waitFor(() => {
      expect(screen.getByText('Invalid username/email or password')).toBeInTheDocument();
    });
  });

  it('validates minimum password length during registration', async () => {
    const user = userEvent.setup();
    renderWithProviders('/register');

    await user.type(screen.getByPlaceholderText('Alice Johnson'), 'Bob Builder');
    await user.type(screen.getByPlaceholderText('alice.dev'), 'bob.dev');
    await user.type(screen.getByPlaceholderText('alice@devpulse.io'), 'bob@devpulse.io');
    await user.type(screen.getByPlaceholderText('Create a strong password'), 'short');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    expect(screen.getByText('Password must be at least 8 characters.')).toBeInTheDocument();
    expect(authApi.register).not.toHaveBeenCalled();
  });

  it('clears session and redirects to /login when stored JWT fails startup validation', async () => {
    localStorage.setItem('devpulse_token', 'expired.jwt.token');
    localStorage.setItem('devpulse_user', JSON.stringify({ id: 1, username: 'alice.dev', roles: ['DEVELOPER'] }));
    userApi.getMe.mockRejectedValue({ response: { status: 401 } });

    renderWithProviders('/dashboard');

    await waitFor(() => {
      expect(screen.getByText('Sign in to DevPulse')).toBeInTheDocument();
      expect(localStorage.getItem('devpulse_token')).toBeNull();
      expect(localStorage.getItem('devpulse_user')).toBeNull();
    });
  });

  it('clears session via axiosClient 401 interceptor and redirects protected view to /login', async () => {
    const { default: axiosClient } = await import('../api/axiosClient');
    const authUser = { id: 1, username: 'alice.dev', roles: ['DEVELOPER'] };
    localStorage.setItem('devpulse_token', 'valid-then-expired');
    localStorage.setItem('devpulse_user', JSON.stringify(authUser));
    userApi.getMe.mockResolvedValue(authUser);

    window.history.pushState({}, '', '/dashboard');
    renderWithProviders('/dashboard');

    await waitFor(() => {
      expect(screen.getByText('Private Dashboard')).toBeInTheDocument();
    });

    const rejectedHandler = axiosClient.interceptors.response.handlers[0].rejected;
    await expect(rejectedHandler({ response: { status: 401 } })).rejects.toEqual({ response: { status: 401 } });

    await waitFor(() => {
      expect(localStorage.getItem('devpulse_token')).toBeNull();
      expect(localStorage.getItem('devpulse_user')).toBeNull();
      expect(screen.getByText('Sign in to DevPulse')).toBeInTheDocument();
    });
  });
});
