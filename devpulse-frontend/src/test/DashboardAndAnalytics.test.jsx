import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ToastProvider } from '../context/ToastContext';
import DashboardPage from '../pages/DashboardPage';
import AnalyticsPage from '../pages/AnalyticsPage';
import { analyticsApi, dashboardApi, projectApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    dashboardApi: { getSummary: vi.fn() },
    analyticsApi: { getDeveloperAnalytics: vi.fn() },
    projectApi: { ...actual.projectApi, list: vi.fn() },
  };
});

describe('Dashboard & Analytics Rendering', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    projectApi.list.mockResolvedValue({
      content: [{ id: 1, projectKey: 'DP', name: 'DevPulse Core', status: 'ACTIVE' }],
    });
  });

  it('renders dashboard KPI metrics and charts from backend summary API', async () => {
    dashboardApi.getSummary.mockResolvedValue({
      totalProjects: 1,
      totalRepositories: 3,
      totalCommits: 42,
      openPullRequests: 2,
      mergedPullRequests: 8,
      openIssues: 4,
      resolvedIssues: 12,
      totalTasks: 10,
      completedTasks: 7,
      overdueTasks: 1,
      projectHealthScore: 84,
      avgPrCycleTimeHours: 7.5,
      avgPrReviewComments: 3.2,
      reviewedPrRatePercent: 80,
      weeklyCommits: [{ week: 'Nov 23', commits: 12, additions: 300, deletions: 40 }],
      monthlyRepoActivity: [{ month: 'Nov 26', commits: 42, pullRequests: 10, issuesResolved: 12 }],
      issueResolutionTrend: [{ period: 'Nov 30', opened: 4, resolved: 6 }],
      developerComparison: [
        { userId: 1, username: 'alice', fullName: 'Alice', commits: 20, pullRequestsMerged: 5, issuesResolved: 6, tasksCompleted: 4, productivityScore: 91 },
      ],
      projectProgress: [
        { projectId: 1, projectKey: 'DP', name: 'DevPulse Core', status: 'ACTIVE', totalTasks: 10, completedTasks: 7, openIssues: 4, resolvedIssues: 12, completionPercent: 70, healthScore: 84 },
      ],
      recentActivity: [
        { id: 1, action: 'ISSUE_RESOLVED', description: 'Resolved DP-1', username: 'alice', createdAt: new Date().toISOString() },
      ],
    });

    render(
      <ToastProvider>
        <MemoryRouter>
          <DashboardPage />
        </MemoryRouter>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Engineering Command Center')).toBeInTheDocument();
      expect(screen.getByText('84%')).toBeInTheDocument();
      expect(screen.getByText('42')).toBeInTheDocument();
      expect(screen.getByText('Weekly Commits')).toBeInTheDocument();
      expect(screen.getByText(/8 merged · 7\.5h avg cycle/i)).toBeInTheDocument();
      expect(screen.getByText(/300 additions \/ 40 deletions/i)).toBeInTheDocument();
      expect(screen.getByText('Resolved DP-1')).toBeInTheDocument();
    });
  });

  it('displays error banner when dashboard API fails', async () => {
    dashboardApi.getSummary.mockRejectedValue({
      response: { data: { message: 'Database unavailable' } },
    });

    render(
      <ToastProvider>
        <MemoryRouter>
          <DashboardPage />
        </MemoryRouter>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Database unavailable')).toBeInTheDocument();
    });
  });

  it('renders advanced analytics charts, PR cycle-time, review stats, and productivity trends toggle', async () => {
    const user = userEvent.setup();
    analyticsApi.getDeveloperAnalytics.mockResolvedValue({
      windowDays: 30,
      avgIssueResolutionHours: 6.5,
      developers: [
        {
          userId: 1,
          username: 'alice',
          fullName: 'Alice Johnson',
          jobTitle: 'Staff Engineer',
          githubUsername: 'alice-gh',
          commitsCount: 15,
          linesAdded: 400,
          linesDeleted: 80,
          pullRequestsOpened: 5,
          pullRequestsMerged: 4,
          prMergeRatePercent: 80,
          issuesAssigned: 4,
          issuesResolved: 3,
          avgResolutionHours: 6.5,
          tasksAssigned: 4,
          tasksCompleted: 4,
          onTimeTaskRatePercent: 100,
          productivityScore: 92,
          prReviewComments: 9,
          avgPrCycleTimeHours: 11.2,
        },
      ],
      commitTrend: [{ date: 'Dec 1', commits: 5, pullRequests: 2, resolvedIssues: 1 }],
      weeklyCommits: [{ week: 'Nov 25', commits: 15, additions: 400, deletions: 80 }],
      monthlyCommits: [{ month: 'Nov 26', commits: 15, pullRequests: 5, additions: 400, deletions: 80 }],
      prMergeTrends: [{ period: 'Nov 30', opened: 5, merged: 4, closed: 0 }],
      issueResolutionTrends: [{ period: 'Nov 30', opened: 4, resolved: 3, avgResolutionHours: 6.5 }],
      projectComparison: [{ projectId: 1, projectKey: 'DP', projectName: 'DevPulse Core', completionPercent: 80, healthScore: 88 }],
      repositoryActivityHistory: [
        {
          repositoryId: 10,
          fullName: 'devpulse/core-api',
          projectKey: 'DP',
          primaryLanguage: 'Java',
          syncStatus: 'SYNCED',
          commitsCount: 15,
          pullRequestsCount: 5,
          mergedPrCount: 4,
          issuesCount: 4,
          starsCount: 12,
          lastSyncedAt: new Date().toISOString(),
        },
      ],
      teamActivity: [],
      prCycleTimeAnalytics: {
        mergedPrCount: 4,
        avgCycleTimeHours: 11.2,
        medianCycleTimeHours: 9.5,
        minCycleTimeHours: 4.0,
        maxCycleTimeHours: 22.0,
        openPrAvgAgeHours: 14.0,
        weeklyTrend: [{ period: 'Nov 30', mergedCount: 4, avgCycleTimeHours: 11.2 }],
      },
      prReviewStatistics: {
        totalPrs: 5,
        mergedPrs: 4,
        openPrs: 1,
        closedUnmergedPrs: 0,
        reviewedPrsCount: 4,
        reviewedPrRatePercent: 80.0,
        totalReviewComments: 14,
        avgReviewCommentsPerPr: 2.8,
        totalAdditions: 520,
        totalDeletions: 110,
        avgDiffLinesPerPr: 126.0,
      },
      weeklyProductivityTrends: [
        { period: 'Nov 25', commits: 15, additions: 400, deletions: 80, pullRequestsMerged: 4, issuesResolved: 3, tasksCompleted: 4, productivityScore: 92 },
      ],
      monthlyProductivityTrends: [
        { period: 'Nov 26', commits: 15, additions: 400, deletions: 80, pullRequestsMerged: 4, issuesResolved: 3, tasksCompleted: 4, productivityScore: 92 },
      ],
    });

    render(
      <ToastProvider>
        <MemoryRouter>
          <AnalyticsPage />
        </MemoryRouter>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Advanced Engineering Analytics')).toBeInTheDocument();
      expect(screen.getAllByText('6.5h').length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText('11.2h')).toBeInTheDocument();
      expect(screen.getByText('80%')).toBeInTheDocument();
      expect(screen.getByText(/14 comments \(2\.8\/PR\)/i)).toBeInTheDocument();
      expect(screen.getByText('9 comments · 11.2h')).toBeInTheDocument();
      expect(screen.getByText('+400 / -80')).toBeInTheDocument();
      expect(screen.getByText('devpulse/core-api')).toBeInTheDocument();
      expect(screen.getByText('Alice Johnson')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /^monthly$/i }));
    expect(screen.getByText(/Monthly composite productivity index/i)).toBeInTheDocument();
  });
});
