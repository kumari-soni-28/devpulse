import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import ProjectDetailsPage from '../pages/ProjectDetailsPage';
import RepositoriesPage from '../pages/RepositoriesPage';
import TasksPage from '../pages/TasksPage';
import SettingsPage from '../pages/SettingsPage';
import { githubApi, issueApi, projectApi, repositoryApi, taskApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn(), list: vi.fn(), changePassword: vi.fn() },
    projectApi: {
      list: vi.fn(),
      getById: vi.fn(),
      getHealth: vi.fn(),
      captureHealthSnapshot: vi.fn(),
      getMembers: vi.fn(),
    },
    repositoryApi: { list: vi.fn(), create: vi.fn(), update: vi.fn(), sync: vi.fn(), remove: vi.fn() },
    issueApi: { list: vi.fn() },
    taskApi: { list: vi.fn(), create: vi.fn(), updateStatus: vi.fn(), assign: vi.fn(), updateDeadline: vi.fn(), remove: vi.fn() },
    githubApi: { getStatus: vi.fn(), getAuthorizeUrl: vi.fn(), completeCallback: vi.fn(), disconnect: vi.fn(), listRemoteRepos: vi.fn(), importRepo: vi.fn() },
  };
});

function setupManagerAuth() {
  const manager = { id: 1, username: 'pm.one', fullName: 'PM One', roles: ['PROJECT_MANAGER'] };
  localStorage.setItem('devpulse_token', 'valid-jwt');
  localStorage.setItem('devpulse_user', JSON.stringify(manager));
  userApi.getMe.mockResolvedValue(manager);
}

describe('Project Health, Repositories, Tasks, and Settings Pages', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    setupManagerAuth();
  });

  it('renders Smart Project Health breakdown and captures a snapshot', async () => {
    const user = userEvent.setup();
    projectApi.getById.mockResolvedValue({
      id: 1,
      name: 'DevPulse Core',
      projectKey: 'DPC',
      status: 'ACTIVE',
      ownerFullName: 'PM One',
      targetEndDate: '2026-12-31',
    });
    const healthPayload = {
      projectId: 1,
      score: 86,
      healthStatus: 'HEALTHY',
      insufficientData: false,
      summaryExplanation: 'Project is HEALTHY (86/100).',
      recommendations: ['Keep PR turnaround under 24h'],
      contributions: [
        {
          key: 'ISSUE_RESOLUTION_RATE',
          label: 'Issue Resolution Rate',
          rawValue: '8/10 resolved',
          normalizedScore: 80,
          weightPercent: 25,
          weightedContribution: 20,
          dataAvailable: true,
          explanation: '80% of project issues are resolved.',
        },
      ],
      history: [{ id: 1, score: 86, recordedAt: new Date().toISOString() }],
    };
    projectApi.getHealth.mockResolvedValue(healthPayload);
    projectApi.captureHealthSnapshot.mockResolvedValue(healthPayload);
    projectApi.getMembers.mockResolvedValue({ content: [], totalElements: 3 });
    repositoryApi.list.mockResolvedValue({ content: [], totalElements: 2 });
    issueApi.list.mockResolvedValue({ content: [], totalElements: 18 });
    taskApi.list.mockResolvedValue({ content: [], totalElements: 27 });
    userApi.list.mockResolvedValue({ content: [] });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={['/projects/1']}>
            <Routes>
              <Route path="/projects/:id" element={<ProjectDetailsPage />} />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Smart Project Health Breakdown')).toBeInTheDocument();
      expect(screen.getByText('86/100')).toBeInTheDocument();
      expect(screen.getByText('Issue Resolution Rate')).toBeInTheDocument();
      expect(screen.getByText('18 / 27')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /capture snapshot/i }));
    await waitFor(() => {
      expect(projectApi.captureHealthSnapshot).toHaveBeenCalledWith('1');
    });
  });

  it('renders repositories and triggers repository sync', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list.mockResolvedValue({
      content: [
        {
          id: 9,
          projectId: 1,
          projectKey: 'DPC',
          fullName: 'spring-projects/spring-petclinic',
          primaryLanguage: 'Java',
          starsCount: 7500,
          forksCount: 2300,
          syncStatus: 'SYNCED',
          lastSyncedAt: new Date().toISOString(),
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    repositoryApi.sync.mockResolvedValue({ id: 9, syncStatus: 'SYNCED' });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('spring-projects/spring-petclinic')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /^sync$/i }));
    await waitFor(() => {
      expect(repositoryApi.sync).toHaveBeenCalledWith(9);
    });
  });

  it('renders tasks with overdue badge and updates task status', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    userApi.list.mockResolvedValue({ content: [{ id: 2, fullName: 'Alex Dev' }] });
    taskApi.list.mockResolvedValue({
      content: [
        {
          id: 31,
          projectKey: 'DPC',
          title: 'Write integration tests',
          priority: 'HIGH',
          status: 'TODO',
          overdue: true,
          dueDate: '2026-11-25',
          estimatedHours: 4,
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    taskApi.updateStatus.mockResolvedValue({ id: 31, status: 'DONE' });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <TasksPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Write integration tests')).toBeInTheDocument();
      expect(screen.getByText('OVERDUE')).toBeInTheDocument();
    });

    const statusSelect = screen.getByDisplayValue('TODO');
    await user.selectOptions(statusSelect, 'DONE');
    await waitFor(() => {
      expect(taskApi.updateStatus).toHaveBeenCalledWith(31, 'DONE', null);
    });
  });

  it('displays GitHub connection status in SettingsPage', async () => {
    githubApi.getStatus.mockResolvedValue({
      connected: true,
      githubLogin: 'alice-gh',
      tokenScope: 'repo read:user',
      connectedAt: new Date().toISOString(),
      oauthConfigured: true,
      rateLimit: { limit: 5000, remaining: 4992, resetAt: new Date().toISOString() },
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <SettingsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('@alice-gh')).toBeInTheDocument();
      expect(screen.getByText('4992')).toBeInTheDocument();
    });
  });

  it('handles GitHub OAuth denial error and clears callback query params in SettingsPage', async () => {
    githubApi.getStatus.mockResolvedValue({
      connected: false,
      oauthConfigured: true,
    });

    function LocationSpy() {
      const loc = useLocation();
      return <span data-testid="loc-search">{loc.search}</span>;
    }

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter
            initialEntries={[
              '/settings?github_oauth=callback&error=access_denied&error_description=User+denied+access&state=sensitive-state-xyz',
            ]}
          >
            <Routes>
              <Route
                path="/settings"
                element={
                  <>
                    <SettingsPage />
                    <LocationSpy />
                  </>
                }
              />
            </Routes>
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(
        screen.getByText('GitHub authorization was denied. Your GitHub account was not connected.')
      ).toBeInTheDocument();
      expect(screen.getByTestId('loc-search').textContent).toBe('');
    });
    expect(githubApi.completeCallback).not.toHaveBeenCalled();
    expect(screen.queryByText(/sensitive-state-xyz/)).not.toBeInTheDocument();
  });

  it('autofills complete Display Name from owner/repo and preserves manual overrides', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /connect repository/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /connect repository/i }));
    const fullNameInput = screen.getByPlaceholderText('spring-projects/spring-petclinic');
    const displayNameInput = screen.getByPlaceholderText('spring-petclinic');

    await user.type(fullNameInput, 'spring-projects/spring-petclinic');
    expect(displayNameInput).toHaveValue('spring-petclinic');

    await user.clear(displayNameInput);
    await user.type(displayNameInput, 'Custom PetClinic');
    await user.clear(fullNameInput);
    await user.type(fullNameInput, 'spring-projects/spring-boot');

    expect(displayNameInput).toHaveValue('Custom PetClinic');
  });

  it('connects a repository using Connect Repository workflow and does not render duplicate Import from GitHub button', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list
      .mockResolvedValueOnce({ content: [], page: 0, totalPages: 0, totalElements: 0 })
      .mockResolvedValueOnce({
        content: [
          {
            id: 21,
            projectId: 1,
            projectKey: 'DPC',
            fullName: 'kumari-soni-28/devpulse',
            starsCount: 0,
            forksCount: 0,
            syncStatus: 'PENDING',
          },
        ],
        page: 0,
        totalPages: 1,
        totalElements: 1,
      });
    repositoryApi.create.mockResolvedValue({
      id: 21,
      projectId: 1,
      projectKey: 'DPC',
      fullName: 'kumari-soni-28/devpulse',
      syncStatus: 'PENDING',
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /connect repository/i })).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /import from github/i })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /connect repository/i }));
    await user.type(screen.getByPlaceholderText('spring-projects/spring-petclinic'), 'kumari-soni-28/devpulse');
    await user.click(screen.getByRole('button', { name: /^connect$/i }));

    await waitFor(() => {
      expect(repositoryApi.create).toHaveBeenCalledWith({
        projectId: 1,
        name: 'devpulse',
        fullName: 'kumari-soni-28/devpulse',
        repoUrl: 'https://github.com/kumari-soni-28/devpulse',
        defaultBranch: 'main',
        primaryLanguage: '',
        description: '',
        provider: 'GITHUB',
      });
      expect(screen.getByText('kumari-soni-28/devpulse')).toBeInTheDocument();
    });
  });

  it('rejects bare GitHub username and auto-populates fields from GitHub picker in Connect Repository modal', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 });
    githubApi.listRemoteRepos.mockResolvedValue({
      items: [
        {
          githubId: 901,
          name: 'devpulse-private',
          fullName: 'kumari-soni-28/devpulse-private',
          ownerLogin: 'kumari-soni-28',
          htmlUrl: 'https://github.com/kumari-soni-28/devpulse-private',
          defaultBranch: 'main',
          primaryLanguage: 'Java',
          description: 'Private engineering platform',
          isPrivate: true,
          alreadyImported: false,
        },
      ],
      rateLimit: { limit: 5000, remaining: 4990 },
    });
    repositoryApi.create.mockResolvedValue({
      id: 35,
      projectId: 1,
      projectKey: 'DPC',
      fullName: 'kumari-soni-28/devpulse-private',
      isPrivate: true,
      syncStatus: 'PENDING',
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /connect repository/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /connect repository/i }));

    await waitFor(() => {
      expect(screen.getByText('kumari-soni-28/devpulse-private')).toBeInTheDocument();
      expect(screen.getByText('Private')).toBeInTheDocument();
    });

    // Attempting to submit bare username should be blocked client-side
    const fullNameInput = screen.getByPlaceholderText('spring-projects/spring-petclinic');
    await user.type(fullNameInput, 'kumari-soni-28');
    await user.type(screen.getByPlaceholderText('https://github.com/spring-projects/spring-petclinic'), 'https://github.com/kumari-soni-28');
    await user.click(screen.getByRole('button', { name: /^connect$/i }));

    expect(
      screen.getByText(/Full name must follow owner\/repository format/i)
    ).toBeInTheDocument();
    expect(repositoryApi.create).not.toHaveBeenCalled();

    // Selecting from remote GitHub list auto-populates valid owner/repo and submits cleanly
    await user.click(screen.getByRole('button', { name: /^select$/i }));
    expect(fullNameInput).toHaveValue('kumari-soni-28/devpulse-private');

    await user.click(screen.getByRole('button', { name: /^connect$/i }));
    await waitFor(() => {
      expect(repositoryApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          projectId: 1,
          fullName: 'kumari-soni-28/devpulse-private',
          name: 'devpulse-private',
          primaryLanguage: 'Java',
          description: 'Private engineering platform',
          isPrivate: true,
        })
      );
    });
  });

  it('shows Retry action for FAILED sync rows and updates autoSyncEnabled in Edit modal', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list.mockResolvedValue({
      content: [
        {
          id: 42,
          projectId: 1,
          projectKey: 'DPC',
          name: 'failing-repo',
          fullName: 'acme/failing-repo',
          repoUrl: 'https://github.com/acme/failing-repo',
          defaultBranch: 'main',
          primaryLanguage: 'TypeScript',
          starsCount: 4,
          forksCount: 1,
          isPrivate: false,
          autoSyncEnabled: true,
          branchesCount: 2,
          syncStatus: 'FAILED',
          syncError: 'GitHub OAuth token expired',
          lastSyncedAt: new Date().toISOString(),
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    repositoryApi.update.mockResolvedValue({ id: 42, autoSyncEnabled: false });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('acme/failing-repo')).toBeInTheDocument();
    });

    expect(screen.getByRole('button', { name: /^retry$/i })).toBeInTheDocument();
    expect(screen.getByText('GitHub OAuth token expired')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Edit acme/failing-repo' }));
    const autoSyncCheckbox = screen.getByLabelText(/Enable automatic scheduled synchronization/i);
    expect(autoSyncCheckbox).toBeChecked();

    await user.click(autoSyncCheckbox);
    await user.click(screen.getByRole('button', { name: /save changes/i }));

    await waitFor(() => {
      expect(repositoryApi.update).toHaveBeenCalledWith(
        42,
        expect.objectContaining({
          name: 'failing-repo',
          autoSyncEnabled: false,
        })
      );
    });
  });

  it('refreshes profile and notifies layout when disconnecting GitHub in SettingsPage', async () => {
    const user = userEvent.setup();
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    const eventSpy = vi.fn();
    window.addEventListener('devpulse:github-status-changed', eventSpy);

    githubApi.getStatus.mockResolvedValue({
      connected: true,
      oauthConfigured: true,
      githubLogin: 'alice-gh',
      scopes: 'read:user,repo',
    });
    githubApi.disconnect.mockResolvedValue({});

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <SettingsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('@alice-gh')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /disconnect/i }));

    await waitFor(() => {
      expect(githubApi.disconnect).toHaveBeenCalled();
      expect(eventSpy).toHaveBeenCalled();
    });

    window.removeEventListener('devpulse:github-status-changed', eventSpy);
  });

  it('displays API quota and disables Retry while rate-limit cooldown is active on RepositoriesPage', async () => {
    const futureRetry = new Date(Date.now() + 1800 * 1000).toISOString();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DP', name: 'DevPulse' }] });
    repositoryApi.list.mockResolvedValue({
      content: [
        {
          id: 55,
          projectId: 1,
          projectKey: 'DP',
          name: 'metro-route-finder',
          fullName: 'Kartik-Yadav0001/metro-route-finder',
          repoUrl: 'https://github.com/Kartik-Yadav0001/metro-route-finder',
          defaultBranch: 'main',
          syncStatus: 'FAILED',
          syncError: 'GitHub API rate limit exceeded.',
          rateLimitRemaining: 0,
          rateLimitLimit: 60,
          nextRetryAt: futureRetry,
          autoSyncEnabled: true,
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <RepositoriesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Kartik-Yadav0001/metro-route-finder')).toBeInTheDocument();
    });

    expect(screen.getByText('API Quota: 0/60')).toBeInTheDocument();
    const cooldownBtn = screen.getByRole('button', { name: /cooldown/i });
    expect(cooldownBtn).toBeDisabled();
  });
});
