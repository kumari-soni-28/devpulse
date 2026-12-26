import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import DevelopersPage from '../pages/DevelopersPage';
import ProfilePage from '../pages/ProfilePage';
import RepositoryDetailsPage from '../pages/RepositoryDetailsPage';
import SettingsPage from '../pages/SettingsPage';
import { githubApi, repositoryApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: {
      getMe: vi.fn(),
      updateMe: vi.fn(),
      list: vi.fn(),
      updateRoles: vi.fn(),
      changePassword: vi.fn(),
    },
    repositoryApi: {
      getDetails: vi.fn(),
      getCommits: vi.fn(),
      getPullRequests: vi.fn(),
      getIssues: vi.fn(),
      sync: vi.fn(),
    },
    githubApi: {
      getStatus: vi.fn(),
      getAuthorizeUrl: vi.fn(),
      completeCallback: vi.fn(),
      disconnect: vi.fn(),
    },
  };
});

function setupAdminAuth() {
  const admin = {
    id: 1,
    username: 'admin.user',
    email: 'admin@devpulse.io',
    fullName: 'Admin User',
    jobTitle: 'Staff Engineer',
    githubUsername: 'admin-gh',
    avatarUrl: 'https://avatars.githubusercontent.com/u/1?v=4',
    bio: 'Platform lead',
    roles: ['ADMIN'],
    createdAt: new Date().toISOString(),
  };
  localStorage.setItem('devpulse_token', 'valid-jwt');
  localStorage.setItem('devpulse_user', JSON.stringify(admin));
  userApi.getMe.mockResolvedValue(admin);
  return admin;
}

describe('Developers, Profile, Repository Details, and OAuth Callback', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    setupAdminAuth();
  });

  it('renders RepositoryDetailsPage commits, PRs, issues, and contributors tabs', async () => {
    const user = userEvent.setup();
    repositoryApi.getDetails.mockResolvedValue({
      repository: {
        id: 7,
        fullName: 'org/devpulse-api',
        repoUrl: 'https://github.com/org/devpulse-api',
        defaultBranch: 'main',
        primaryLanguage: 'Java',
        syncStatus: 'SYNCED',
        starsCount: 99,
        forksCount: 12,
        openIssuesCount: 3,
      },
      totalCommits: 25,
      totalPullRequests: 8,
      openPullRequests: 2,
      mergedPullRequests: 6,
      trackedIssuesCount: 3,
      contributors: [
        { authorName: 'Alice', authorEmail: 'alice@devpulse.io', commits: 15, prs: 5, mergedPrs: 4, additions: 300, deletions: 40 },
      ],
    });
    repositoryApi.getCommits.mockResolvedValue({ content: [], totalElements: 25, totalPages: 1 });
    repositoryApi.getPullRequests.mockResolvedValue({ content: [], totalElements: 8, totalPages: 1 });
    repositoryApi.getIssues.mockResolvedValue({ content: [], totalElements: 3, totalPages: 1 });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={['/repositories/7']}>
            <Routes>
              <Route path="/repositories/:id" element={<RepositoryDetailsPage />} />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('org/devpulse-api')).toBeInTheDocument();
      expect(screen.getByText('25')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /contributors \(1\)/i }));
    expect(screen.getByText('Alice')).toBeInTheDocument();
  });

  it('lists engineering team and saves role updates for ADMIN', async () => {
    const user = userEvent.setup();
    userApi.list.mockResolvedValue({
      content: [
        { id: 2, username: 'dev.maya', fullName: 'Maya Lin', email: 'maya@devpulse.io', jobTitle: 'Backend Dev', githubUsername: 'maya-gh', roles: ['DEVELOPER'], active: true },
      ],
      totalPages: 1,
      totalElements: 1,
    });
    userApi.updateRoles.mockResolvedValue({ id: 2, roles: ['DEVELOPER', 'PROJECT_MANAGER'] });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <DevelopersPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Maya Lin')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /roles/i }));
    await user.click(screen.getByLabelText(/PROJECT MANAGER/i));
    await user.click(screen.getByRole('button', { name: /update roles/i }));

    await waitFor(() => {
      expect(userApi.updateRoles).toHaveBeenCalledWith(2, ['DEVELOPER', 'PROJECT_MANAGER']);
    });
  });

  it('renders user avatar and submits profile updates', async () => {
    const user = userEvent.setup();
    userApi.updateMe.mockResolvedValue({});

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <ProfilePage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByAltText('Admin User')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /save profile/i }));
    await waitFor(() => {
      expect(userApi.updateMe).toHaveBeenCalled();
    });
  });

  it('completes GitHub OAuth callback when code and state query params are present', async () => {
    githubApi.getStatus.mockResolvedValue({
      connected: true,
      githubLogin: 'admin-gh',
      tokenScope: 'repo',
      oauthConfigured: true,
    });
    githubApi.completeCallback.mockResolvedValue({
      connected: true,
      githubLogin: 'admin-gh',
      tokenScope: 'repo',
      oauthConfigured: true,
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={['/settings?code=gh_code_1&state=oauth-state-uuid']}>
            <Routes>
              <Route path="/settings" element={<SettingsPage />} />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(githubApi.completeCallback).toHaveBeenCalledWith({
        code: 'gh_code_1',
        state: 'oauth-state-uuid',
      });
      expect(screen.getByText('@admin-gh')).toBeInTheDocument();
    });
  });

  it('displays sync progress, API quota, next retry time, and cooldown gating on RepositoryDetailsPage', async () => {
    const futureRetry = new Date(Date.now() + 900 * 1000).toISOString();
    repositoryApi.getDetails.mockResolvedValue({
      repository: {
        id: 10,
        fullName: 'Kartik-Yadav0001/metro-route-finder',
        repoUrl: 'https://github.com/Kartik-Yadav0001/metro-route-finder',
        defaultBranch: 'main',
        primaryLanguage: 'Java',
        syncStatus: 'FAILED',
        syncError: 'GitHub API rate limit exceeded.',
        lastSyncedAt: new Date(Date.now() - 3600 * 1000).toISOString(),
        rateLimitRemaining: 0,
        rateLimitLimit: 60,
        rateLimitResetAt: futureRetry,
        nextRetryAt: futureRetry,
        starsCount: 4,
        forksCount: 1,
        openIssuesCount: 0,
      },
      totalCommits: 12,
      totalPullRequests: 2,
      openPullRequests: 1,
      mergedPullRequests: 1,
      trackedIssuesCount: 0,
      contributors: [],
    });
    repositoryApi.getCommits.mockResolvedValue({ content: [], totalElements: 12, totalPages: 1 });
    repositoryApi.getPullRequests.mockResolvedValue({ content: [], totalElements: 2, totalPages: 1 });
    repositoryApi.getIssues.mockResolvedValue({ content: [], totalElements: 0, totalPages: 1 });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={['/repositories/10']}>
            <Routes>
              <Route path="/repositories/:id" element={<RepositoryDetailsPage />} />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Kartik-Yadav0001/metro-route-finder')).toBeInTheDocument();
    });

    expect(screen.getByText('Paused after failure')).toBeInTheDocument();
    expect(screen.getByText('0 / 60 remaining')).toBeInTheDocument();
    expect(screen.getByText('GitHub API rate limit exceeded.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /retry in/i })).toBeDisabled();
  });
});
