import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import ProjectsPage from '../pages/ProjectsPage';
import IssuesPage from '../pages/IssuesPage';
import ReportsPage from '../pages/ReportsPage';
import { issueApi, projectApi, reportApi, repositoryApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn(), list: vi.fn() },
    projectApi: { list: vi.fn(), create: vi.fn(), update: vi.fn(), remove: vi.fn() },
    repositoryApi: { list: vi.fn() },
    issueApi: { list: vi.fn(), create: vi.fn(), getHistory: vi.fn(), updateStatus: vi.fn(), assign: vi.fn(), updatePriority: vi.fn(), remove: vi.fn() },
    reportApi: { list: vi.fn(), generate: vi.fn(), exportReport: vi.fn() },
  };
});

function setupManagerAuth() {
  const manager = { id: 1, username: 'pm.one', fullName: 'PM One', roles: ['PROJECT_MANAGER'] };
  localStorage.setItem('devpulse_token', 'valid-jwt');
  localStorage.setItem('devpulse_user', JSON.stringify(manager));
  userApi.getMe.mockResolvedValue(manager);
}

describe('Projects, Issues, and Reports Workflows', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    setupManagerAuth();
  });

  it('lists projects and creates a new project via modal form', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({
      content: [
        {
          id: 1,
          name: 'DevPulse Core',
          projectKey: 'DPC',
          status: 'ACTIVE',
          ownerFullName: 'PM One',
          memberCount: 2,
          repositoryCount: 1,
          targetEndDate: '2026-12-31',
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    projectApi.create.mockResolvedValue({ id: 2, projectKey: 'API', name: 'API Gateway' });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <ProjectsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('DevPulse Core')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /new project/i }));
    await user.type(screen.getByPlaceholderText('DevPulse Core'), 'API Gateway');
    await user.type(screen.getByPlaceholderText('DPC'), 'API');
    await user.click(screen.getByRole('button', { name: /create project/i }));

    await waitFor(() => {
      expect(projectApi.create).toHaveBeenCalledWith(
        expect.objectContaining({ name: 'API Gateway', projectKey: 'API' })
      );
    });
  });

  it('renders issues with overdue badges and opens activity timeline modal', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    repositoryApi.list.mockResolvedValue({ content: [] });
    userApi.list.mockResolvedValue({ content: [{ id: 2, fullName: 'Alex Dev' }] });
    issueApi.list.mockResolvedValue({
      content: [
        {
          id: 11,
          projectId: 1,
          projectKey: 'DPC',
          issueKey: 'DPC-1',
          title: 'Memory leak in sync scheduler',
          issueType: 'BUG',
          status: 'OPEN',
          priority: 'CRITICAL',
          severity: 'BLOCKER',
          ageDays: 16,
          overdue: true,
          dueDate: '2026-11-20',
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    issueApi.getHistory.mockResolvedValue([
      {
        id: 100,
        eventType: 'CREATED',
        fieldName: 'status',
        fromValue: null,
        toValue: 'OPEN',
        notes: 'Initial bug triage',
        changedByUsername: 'pm.one',
        createdAt: new Date().toISOString(),
      },
    ]);

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <IssuesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('DPC-1')).toBeInTheDocument();
      expect(screen.getByText('OVERDUE')).toBeInTheDocument();
      expect(screen.getByText(/Age: 16d/)).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /history/i }));
    await waitFor(() => {
      expect(screen.getByText(/Activity Timeline — DPC-1/)).toBeInTheDocument();
      expect(screen.getByText(/"Initial bug triage"/)).toBeInTheDocument();
    });
  });

  it('downloads CSV report when clicking Download CSV', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }] });
    reportApi.list.mockResolvedValue({
      content: [
        {
          id: 5,
          title: 'Weekly Report',
          reportType: 'WEEKLY_PROJECT',
          periodStart: '2026-11-20',
          periodEnd: '2026-11-27',
          generatedByUsername: 'pm.one',
          generatedAt: new Date().toISOString(),
          totalCommits: 10,
          totalPullRequests: 3,
          mergedPullRequests: 2,
          openIssuesCount: 1,
          resolvedIssuesCount: 4,
          completedTasksCount: 5,
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    reportApi.exportReport.mockResolvedValue(new Blob(['Section,Item\nREPORT_SUMMARY,Weekly Report']));

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <ReportsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Weekly Report')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /download csv/i }));
    await waitFor(() => {
      expect(reportApi.exportReport).toHaveBeenCalledWith(5, 'csv');
    });
  });
});
