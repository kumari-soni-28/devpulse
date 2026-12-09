import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import AppLayout from '../components/layout/AppLayout';
import AiCodeReviewPage from '../pages/AiCodeReviewPage';
import ReportsPage from '../pages/ReportsPage';
import SecurityMonitoringPage from '../pages/SecurityMonitoringPage';
import {
  aiReviewApi,
  githubApi,
  notificationApi,
  projectApi,
  reportApi,
  securityApi,
  teamApi,
  userApi,
} from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn() },
    githubApi: { getStatus: vi.fn() },
    notificationApi: {
      list: vi.fn(),
      getUnreadCount: vi.fn(),
      markAsRead: vi.fn(),
      markAllAsRead: vi.fn(),
      dismiss: vi.fn(),
    },
    projectApi: { list: vi.fn() },
    teamApi: { listMembers: vi.fn() },
    reportApi: {
      list: vi.fn(),
      generate: vi.fn(),
      preview: vi.fn(),
      exportCustom: vi.fn(),
      exportReport: vi.fn(),
    },
    aiReviewApi: {
      getConfig: vi.fn(),
      listPullRequests: vi.fn(),
      triggerReview: vi.fn(),
      listHistory: vi.fn(),
      getById: vi.fn(),
      updateFindingStatus: vi.fn(),
    },
    securityApi: {
      getOverview: vi.fn(),
      getEvents: vi.fn(),
      getEventById: vi.fn(),
      getAlerts: vi.fn(),
      updateAlertStatus: vi.fn(),
    },
  };
});

function setupUser(roles = ['ADMIN']) {
  const user = { id: 1, username: 'sec.admin', fullName: 'Sec Admin', roles };
  localStorage.setItem('devpulse_token', 'valid-jwt');
  localStorage.setItem('devpulse_user', JSON.stringify(user));
  userApi.getMe.mockResolvedValue(user);
}

describe('Phase 2 Frontend Workflows: AI Review, Exportable Reports & Security Monitoring', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    window.URL.createObjectURL = vi.fn(() => 'blob:mock-url');
    window.URL.revokeObjectURL = vi.fn();
    setupUser(['ADMIN']);
  });

  it('shows honest unavailable state when AI credentials are missing and allows running review & updating finding status when configured', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DP', name: 'DevPulse' }] });
    aiReviewApi.listPullRequests.mockResolvedValue({
      content: [
        { id: 10, projectKey: 'DP', repositoryFullName: 'acme/app', prNumber: 7, title: 'Fix query', state: 'OPEN' },
      ],
    });
    aiReviewApi.listHistory.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 });
    aiReviewApi.getConfig.mockResolvedValueOnce({
      enabled: true,
      configured: false,
      provider: 'openai-compatible',
      model: 'gpt-4o-mini',
      maxDiffChars: 32000,
      statusMessage: 'External AI credentials are not configured (AI_API_KEY is unset).',
    });

    const { unmount } = render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <AiCodeReviewPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText(/External AI Provider Unavailable/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /run ai code review/i })).toBeDisabled();
    });
    unmount();

    // Now simulate configured provider + finding interaction
    aiReviewApi.getConfig.mockResolvedValue({
      enabled: true,
      configured: true,
      provider: 'openai-compatible',
      model: 'gpt-4o-mini',
      maxDiffChars: 32000,
      statusMessage: 'Ready',
    });
    aiReviewApi.triggerReview.mockResolvedValue({
      id: 88,
      prNumber: 7,
      prTitle: 'Fix query',
      repositoryFullName: 'acme/app',
      requestedByUsername: 'sec.admin',
      model: 'gpt-4o-mini',
      advisoryNotice: 'Advisory AI suggestions only.',
      summary: 'Found one high severity SQL concatenation risk.',
      filesAnalyzed: 2,
      findingsCount: 1,
      secretsRedacted: 1,
      diffTruncated: false,
      createdAt: new Date().toISOString(),
      findings: [
        {
          id: 501,
          severity: 'HIGH',
          category: 'SECURITY_VULNERABILITY',
          status: 'OPEN',
          title: 'Potential SQL injection',
          filePath: 'Repo.java',
          lineReference: 'L45',
          description: 'Raw string concatenation in query.',
          suggestion: 'Use parameterized query binding.',
        },
      ],
    });
    aiReviewApi.updateFindingStatus.mockResolvedValue({
      id: 501,
      severity: 'HIGH',
      category: 'SECURITY_VULNERABILITY',
      status: 'REVIEWED',
      title: 'Potential SQL injection',
      filePath: 'Repo.java',
      lineReference: 'L45',
      description: 'Raw string concatenation in query.',
      suggestion: 'Use parameterized query binding.',
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <AiCodeReviewPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /run ai code review/i })).not.toBeDisabled();
    });

    await user.click(screen.getByRole('button', { name: /run ai code review/i }));
    await waitFor(() => {
      expect(screen.getByText('Potential SQL injection')).toBeInTheDocument();
      expect(screen.getByText(/1 secrets redacted/i)).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /mark reviewed/i }));
    await waitFor(() => {
      expect(aiReviewApi.updateFindingStatus).toHaveBeenCalledWith(501, 'REVIEWED');
    });
  });

  it('previews custom reports, validates date range, and downloads PDF/CSV exports', async () => {
    const user = userEvent.setup();
    projectApi.list.mockResolvedValue({ content: [{ id: 1, projectKey: 'DP', name: 'DevPulse' }] });
    reportApi.list.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 });
    teamApi.listMembers.mockResolvedValue({ content: [{ id: 3, username: 'dev.one', fullName: 'Dev One' }] });
    reportApi.preview.mockResolvedValue({
      title: 'DP - TEAM WORKLOAD',
      projectKey: 'DP',
      projectName: 'DevPulse',
      periodStart: '2026-11-01',
      periodEnd: '2026-11-30',
      summaryMetrics: [{ label: 'Developers', value: '3' }],
      chartBars: [{ label: 'Dev One', value: 4, displayValue: '4 active' }],
      tableHeaders: ['Developer', 'Status'],
      tableRows: [['Dev One (@dev.one)', 'BALANCED']],
      totalRowCount: 1,
    });
    reportApi.exportCustom.mockResolvedValue(new Blob(['%PDF-1.4\n%%EOF']));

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
      expect(screen.getByRole('button', { name: /preview report/i })).not.toBeDisabled();
    });

    // Invalid date range displays validation error
    const endInput = screen.getByLabelText('Export Period End');
    fireEvent.change(endInput, { target: { value: '2020-01-01' } });
    await user.click(screen.getByRole('button', { name: /preview report/i }));
    expect(screen.getByText(/Period End cannot be before Period Start/i)).toBeInTheDocument();

    // Restore valid date range and preview + export PDF
    fireEvent.change(endInput, { target: { value: '2026-12-30' } });
    await user.click(screen.getByRole('button', { name: /preview report/i }));

    await waitFor(() => {
      expect(screen.getByText('DP - TEAM WORKLOAD')).toBeInTheDocument();
      expect(screen.getByRole('cell', { name: 'Dev One (@dev.one)' })).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /export pdf/i }));
    await waitFor(() => {
      expect(reportApi.exportCustom).toHaveBeenCalledWith(expect.objectContaining({ format: 'pdf' }));
    });
  });

  it('renders Security Monitoring dashboard for ADMIN, supports alert acknowledgement, and hides Security Monitor nav from non-ADMIN', async () => {
    const user = userEvent.setup();
    securityApi.getOverview.mockResolvedValue({
      totalEventsLast24h: 12,
      failedLoginsLast24h: 4,
      successfulLoginsLast24h: 7,
      openAlertsCount: 1,
      highSeverityLast24h: 2,
      adminAndConfigChangesLast7d: 1,
      failedLoginAlertThreshold: 3,
      failedLoginWindowSeconds: 300,
      retentionDays: 90,
      trendSeries: [
        { date: '2026-12-08', successfulLogins: 5, failedLogins: 1, suspiciousOrBlocked: 0, adminOrConfigChanges: 1 },
      ],
      openAlerts: [],
    });
    securityApi.getAlerts.mockResolvedValue({
      content: [
        {
          id: 9,
          alertType: 'REPEATED_FAILED_LOGINS',
          severity: 'HIGH',
          status: 'OPEN',
          sourceIp: '203.0.113.55',
          targetIdentifier: 'admin',
          title: 'Repeated failed login attempts detected from 203.0.113.55',
          description: 'Detected 4 failures within 300s.',
          attemptCount: 4,
          detectedAt: new Date().toISOString(),
        },
      ],
    });
    securityApi.getEvents.mockResolvedValue({
      content: [
        {
          id: 71,
          eventType: 'LOGIN_FAILURE',
          severity: 'MEDIUM',
          actorUsername: 'admin',
          sourceIp: '203.0.113.55',
          targetResource: '/api/v1/auth/login',
          outcome: 'FAILURE',
          summary: 'Failed login attempt from 203.0.113.55',
          occurredAt: new Date().toISOString(),
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    securityApi.updateAlertStatus.mockResolvedValue({ id: 9, status: 'ACKNOWLEDGED' });

    const { unmount } = render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <SecurityMonitoringPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText(/Repeated failed login attempts detected/i)).toBeInTheDocument();
      expect(screen.getByText(/Failed login attempt from 203\.0\.113\.55/i)).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: /acknowledge/i }));
    await waitFor(() => {
      expect(securityApi.updateAlertStatus).toHaveBeenCalledWith(9, 'ACKNOWLEDGED');
    });
    unmount();

    // Non-ADMIN nav check in AppLayout
    setupUser(['DEVELOPER']);
    githubApi.getStatus.mockResolvedValue({ connected: false });
    notificationApi.getUnreadCount.mockResolvedValue({ unreadCount: 0 });
    notificationApi.list.mockResolvedValue({ content: [] });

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
      expect(screen.getByText('AI Code Review')).toBeInTheDocument();
      expect(screen.queryByText('Security Monitor')).not.toBeInTheDocument();
    });
  });
});
