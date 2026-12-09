import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import AppLayout from '../components/layout/AppLayout';
import NotificationsPage from '../pages/NotificationsPage';
import TeamWorkloadPage from '../pages/TeamWorkloadPage';
import SprintsPage from '../pages/SprintsPage';
import {
  githubApi,
  notificationApi,
  projectApi,
  sprintApi,
  taskApi,
  teamApi,
  userApi,
  workloadApi,
} from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn() },
    githubApi: { getStatus: vi.fn() },
    projectApi: { list: vi.fn() },
    teamApi: { listMembers: vi.fn() },
    taskApi: { updateStatus: vi.fn() },
    notificationApi: {
      list: vi.fn(),
      getUnreadCount: vi.fn(),
      markAsRead: vi.fn(),
      markAllAsRead: vi.fn(),
      dismiss: vi.fn(),
    },
    workloadApi: {
      getSummary: vi.fn(),
    },
    sprintApi: {
      list: vi.fn(),
      getBoard: vi.fn(),
      create: vi.fn(),
      update: vi.fn(),
      updateStatus: vi.fn(),
      assignItems: vi.fn(),
      moveTask: vi.fn(),
      remove: vi.fn(),
    },
  };
});

function setupUser(roles = ['PROJECT_MANAGER']) {
  const user = {
    id: 10,
    username: 'pm.lead',
    fullName: 'Priya Manager',
    email: 'pm@devpulse.io',
    roles,
    active: true,
  };
  localStorage.setItem('devpulse_token', 'jwt-token');
  localStorage.setItem('devpulse_user', JSON.stringify(user));
  userApi.getMe.mockResolvedValue(user);
}

describe('Phase 1 — Smart Notifications, Team Workload & Sprint Management', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    setupUser(['PROJECT_MANAGER']);
    githubApi.getStatus.mockResolvedValue({ connected: false });
  });

  it('renders navbar NotificationBell unread badge, dropdown filters, mark-read, and dismiss', async () => {
    const user = userEvent.setup();
    notificationApi.getUnreadCount.mockResolvedValue({ unreadCount: 2 });
    notificationApi.list.mockResolvedValue({
      content: [
        {
          id: 501,
          projectId: 1,
          projectKey: 'DPC',
          type: 'TASK_OVERDUE',
          severity: 'WARNING',
          title: 'Overdue task in DPC',
          message: 'Task Finish V10 was due yesterday',
          actionUrl: '/tasks',
          read: false,
          dismissed: false,
          createdAt: new Date().toISOString(),
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    notificationApi.markAsRead.mockResolvedValue({ id: 501, read: true });
    notificationApi.dismiss.mockResolvedValue(undefined);

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter initialEntries={['/dashboard']}>
            <AppLayout />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByTestId('unread-notification-badge')).toHaveTextContent('2');
    });

    await user.click(screen.getByRole('button', { name: 'Notifications' }));
    await waitFor(() => {
      expect(screen.getByText('Overdue task in DPC')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: 'Mark notification 501 as read' }));
    await waitFor(() => {
      expect(notificationApi.markAsRead).toHaveBeenCalledWith(501);
    });

    await user.click(screen.getByRole('button', { name: 'Dismiss notification 501' }));
    await waitFor(() => {
      expect(notificationApi.dismiss).toHaveBeenCalledWith(501);
    });
  });

  it('renders NotificationsPage filters, history toggle, empty state, and error retry', async () => {
    const user = userEvent.setup();
    notificationApi.getUnreadCount.mockResolvedValue({ unreadCount: 1 });
    notificationApi.list
      .mockRejectedValueOnce(new Error('Network down'))
      .mockResolvedValue({
        content: [],
        page: 0,
        totalPages: 0,
        totalElements: 0,
      });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <NotificationsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText(/Network down/i)).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: 'Retry' }));
    await waitFor(() => {
      expect(screen.getByText('No notifications found')).toBeInTheDocument();
    });

    await user.click(screen.getByLabelText(/Show dismissed history/i));
    await waitFor(() => {
      expect(notificationApi.list).toHaveBeenCalledWith(
        expect.objectContaining({ includeDismissed: true })
      );
    });
  });

  it('renders TeamWorkloadPage capacity statuses, unassigned tasks, and filters', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({
      content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }],
    });
    teamApi.listMembers.mockResolvedValue({
      content: [{ userId: 2, username: 'alex.dev', fullName: 'Alex Developer' }],
    });
    workloadApi.getSummary.mockResolvedValue({
      overloadThreshold: 5,
      underutilizedThreshold: 1,
      totalDevelopers: 2,
      overloadedCount: 1,
      underutilizedCount: 1,
      balancedCount: 0,
      totalAssignedTasks: 7,
      unassignedTasksCount: 1,
      completedAssignedTasks: 2,
      overallCompletionPercentage: 28.57,
      statusBreakdown: [
        { status: 'TODO', count: 3 },
        { status: 'IN_PROGRESS', count: 3 },
        { status: 'DONE', count: 2 },
      ],
      developers: [
        {
          userId: 2,
          username: 'alex.dev',
          fullName: 'Alex Developer',
          jobTitle: 'Backend Engineer',
          projectRoles: ['DEVELOPER'],
          totalTasks: 6,
          pendingTasks: 2,
          inProgressTasks: 3,
          completedTasks: 1,
          overdueTasks: 1,
          activeTasks: 5,
          estimatedHours: 24,
          loggedHours: 8,
          completionPercentage: 16.67,
          workloadSharePercent: 85.71,
          workloadLevel: 'OVERLOADED',
          tasks: [],
        },
        {
          userId: 3,
          username: 'sam.dev',
          fullName: 'Sam Junior',
          jobTitle: 'Frontend Engineer',
          projectRoles: ['DEVELOPER'],
          totalTasks: 1,
          pendingTasks: 0,
          inProgressTasks: 0,
          completedTasks: 1,
          overdueTasks: 0,
          activeTasks: 0,
          estimatedHours: 4,
          loggedHours: 4,
          completionPercentage: 100,
          workloadSharePercent: 14.29,
          workloadLevel: 'UNDERUTILIZED',
          tasks: [],
        },
      ],
      unassignedTasks: [
        {
          id: 90,
          projectId: 1,
          projectKey: 'DPC',
          title: 'Triage OAuth timeouts',
          status: 'TODO',
          priority: 'HIGH',
          dueDate: '2026-12-20',
          overdue: false,
          estimatedHours: 3,
          sprintId: null,
          sprintName: null,
        },
      ],
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <TeamWorkloadPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Alex Developer')).toBeInTheDocument();
    });
    expect(screen.getByText('OVERLOADED')).toBeInTheDocument();
    expect(screen.getByText('UNDERUTILIZED')).toBeInTheDocument();
    expect(screen.getByText('Triage OAuth timeouts')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Filter workload by task status'), 'IN_PROGRESS');
    await waitFor(() => {
      expect(workloadApi.getSummary).toHaveBeenCalledWith(
        expect.objectContaining({ status: 'IN_PROGRESS' })
      );
    });
  });

  it('renders SprintsPage board, validates dates in modal, assigns backlog tasks, and transitions status', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({
      content: [{ id: 1, projectKey: 'DPC', name: 'DevPulse Core' }],
    });
    const sprintSummary = {
      id: 11,
      projectId: 1,
      projectKey: 'DPC',
      projectName: 'DevPulse Core',
      name: 'Sprint 1',
      goal: 'Ship notifications & sprints',
      status: 'PLANNED',
      startDate: '2026-12-01',
      endDate: '2026-12-14',
      totalTasks: 1,
      completedTasks: 0,
      remainingTasks: 1,
      todoTasks: 1,
      inProgressTasks: 0,
      blockedTasks: 0,
      inReviewTasks: 0,
      totalEstimatedHours: 4,
      completedEstimatedHours: 0,
      remainingEstimatedHours: 4,
      completionPercentage: 0,
    };
    sprintApi.list.mockResolvedValue([sprintSummary]);
    sprintApi.getBoard.mockResolvedValue({
      sprint: sprintSummary,
      tasks: [
        {
          id: 301,
          projectId: 1,
          projectKey: 'DPC',
          title: 'Build Sprint Board',
          status: 'TODO',
          priority: 'HIGH',
          assigneeUsername: 'alex.dev',
          sprintId: 11,
          sprintName: 'Sprint 1',
        },
      ],
      backlogTasks: [
        {
          id: 302,
          projectId: 1,
          projectKey: 'DPC',
          title: 'Add Burndown Tooltip',
          status: 'TODO',
          priority: 'MEDIUM',
          assigneeUsername: null,
          sprintId: null,
          sprintName: null,
        },
      ],
      availableIssues: [
        {
          id: 401,
          issueKey: 'DPC-12',
          title: 'Fix chart padding',
          priority: 'LOW',
          status: 'OPEN',
        },
      ],
      burndown: {
        points: [
          {
            date: '2026-12-01',
            idealRemainingTasks: 1,
            actualRemainingTasks: 1,
            idealRemainingHours: 4,
            actualRemainingHours: 4,
            completedOnDay: 0,
          },
        ],
      },
    });
    sprintApi.updateStatus.mockResolvedValue({ ...sprintSummary, status: 'ACTIVE' });
    sprintApi.assignItems.mockResolvedValue(sprintSummary);

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <SprintsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Build Sprint Board')).toBeInTheDocument();
    });
    expect(screen.getByText('Add Burndown Tooltip')).toBeInTheDocument();
    expect(screen.getByText('Fix chart padding')).toBeInTheDocument();

    // Assign backlog task to sprint
    await user.click(screen.getByRole('button', { name: /^Add$/i }));
    await waitFor(() => {
      expect(sprintApi.assignItems).toHaveBeenCalledWith(11, { taskIds: [302] });
    });

    // Start planned sprint
    await user.click(screen.getByRole('button', { name: /Start Sprint/i }));
    await waitFor(() => {
      expect(sprintApi.updateStatus).toHaveBeenCalledWith(11, 'ACTIVE');
    });

    // Open New Sprint modal and verify date validation
    await user.click(screen.getByRole('button', { name: /New Sprint/i }));
    await user.type(screen.getByLabelText('Sprint Name'), 'Sprint 2');
    const startInput = screen.getByLabelText('Start Date');
    const endInput = screen.getByLabelText('End Date');
    await user.clear(startInput);
    await user.type(startInput, '2026-12-20');
    await user.clear(endInput);
    await user.type(endInput, '2026-12-10');
    await user.click(screen.getByRole('button', { name: /Create Sprint/i }));

    await waitFor(() => {
      expect(screen.getByText(/End date cannot be before start date/i)).toBeInTheDocument();
    });
    expect(sprintApi.create).not.toHaveBeenCalled();
  });
});
