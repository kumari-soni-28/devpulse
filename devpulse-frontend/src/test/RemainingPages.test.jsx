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
    repositoryApi: { list: vi.fn(), create: vi.fn(), sync: vi.fn(), remove: vi.fn() },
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

  it('refreshes local and remote repositories when import sync fails', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list
      .mockResolvedValueOnce({ content: [], page: 0, totalPages: 0, totalElements: 0 })
      .mockResolvedValueOnce({
        content: [
          {
            id: 15,
            projectId: 1,
            projectKey: 'DPC',
            fullName: 'devpulse-org/private-api',
            starsCount: 0,
            forksCount: 0,
            syncStatus: 'FAILED',
            syncError: 'GitHub API rate limit exceeded.',
          },
        ],
        page: 0,
        totalPages: 1,
        totalElements: 1,
      });

    githubApi.listRemoteRepos
      .mockResolvedValueOnce({
        items: [
          {
            githubId: 501,
            name: 'private-api',
            fullName: 'devpulse-org/private-api',
            htmlUrl: 'https://github.com/devpulse-org/private-api',
            alreadyImported: false,
          },
        ],
        hasNextPage: false,
        rateLimit: null,
      })
      .mockResolvedValueOnce({
        items: [
          {
            githubId: 501,
            name: 'private-api',
            fullName: 'devpulse-org/private-api',
            htmlUrl: 'https://github.com/devpulse-org/private-api',
            alreadyImported: true,
          },
        ],
        hasNextPage: false,
        rateLimit: null,
      });

    githubApi.importRepo.mockRejectedValue({
      response: { status: 502, data: { message: 'GitHub API rate limit exceeded.' } },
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
      expect(screen.getByRole('button', { name: /import from github/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /import from github/i }));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /import & sync/i })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /import & sync/i }));

    await waitFor(() => {
      expect(githubApi.importRepo).toHaveBeenCalledTimes(1);
      expect(repositoryApi.list).toHaveBeenCalledTimes(2);
      expect(githubApi.listRemoteRepos).toHaveBeenCalledTimes(2);
      expect(screen.getByRole('button', { name: /imported/i })).toBeDisabled();
      expect(screen.getAllByText('FAILED').length).toBeGreaterThanOrEqual(2);
      expect(screen.getByTitle('GitHub API rate limit exceeded.')).toBeInTheDocument();
    });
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
});
