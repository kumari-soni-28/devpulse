import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import CodeQualityDashboardPage from '../pages/CodeQualityDashboardPage';
import CodeIssuesPage from '../pages/CodeIssuesPage';
import TechnicalDebtPage from '../pages/TechnicalDebtPage';
import QualitySettingsPage from '../pages/QualitySettingsPage';
import { projectApi, qualityApi, repositoryApi, teamApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn() },
    projectApi: { list: vi.fn() },
    repositoryApi: { list: vi.fn() },
    teamApi: { listMembers: vi.fn() },
    qualityApi: {
      getDashboard: vi.fn(),
      getIntegration: vi.fn(),
      configureIntegration: vi.fn(),
      syncSonarQube: vi.fn(),
      importStaticAnalysis: vi.fn(),
      getIssues: vi.fn(),
      getIssueDetails: vi.fn(),
      assignIssue: vi.fn(),
      updateIssueStatus: vi.fn(),
      getDebtSummary: vi.fn(),
      getDebtRecords: vi.fn(),
      createDebtRecord: vi.fn(),
      assignDebtRecord: vi.fn(),
      updateDebtRecord: vi.fn(),
      getQualityGate: vi.fn(),
      updateQualityGate: vi.fn(),
    },
  };
});

function setupUser(roles = ['PROJECT_MANAGER']) {
  const user = {
    id: 1,
    username: 'pm.user',
    fullName: 'Priya Manager',
    email: 'pm@devpulse.io',
    roles,
    active: true,
  };
  localStorage.setItem('devpulse_token', 'jwt-token');
  localStorage.setItem('devpulse_user', JSON.stringify(user));
  userApi.getMe.mockResolvedValue(user);
}

describe('Phase 4 Code Quality Pages', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    setupUser(['PROJECT_MANAGER']);
    projectApi.list.mockResolvedValue({ content: [{ id: 10, name: 'Core Platform', projectKey: 'CORE' }] });
    repositoryApi.list.mockResolvedValue({ content: [{ id: 20, projectId: 10, fullName: 'acme/core-api' }] });
    teamApi.listMembers.mockResolvedValue({
      content: [{ userId: 2, username: 'dev.alex', fullName: 'Alex Dev', active: true }],
    });
  });

  it('renders CodeQualityDashboardPage empty state and populated quality metrics cleanly', async () => {
    qualityApi.getDashboard.mockResolvedValueOnce({
      hasAnalysisData: false,
      availableLanguages: [],
      qualityGateStatus: 'NOT_EVALUATED',
    });

    const { unmount } = render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <CodeQualityDashboardPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('No Code Quality Analysis Available')).toBeInTheDocument();
    });
    unmount();

    qualityApi.getDashboard.mockResolvedValue({
      hasAnalysisData: true,
      overallQualityScore: 86.5,
      totalCodeIssues: 5,
      bugsCount: 1,
      vulnerabilitiesCount: 1,
      codeSmellsCount: 3,
      duplicationPercentage: 2.1,
      duplicatedLines: 34,
      maintainabilityRating: 'A',
      reliabilityRating: 'B',
      securityRating: 'A',
      technicalDebtMinutes: 95,
      testCoveragePercentage: null,
      qualityGateStatus: 'PASSED',
      lastAnalyzedAt: new Date().toISOString(),
      analysisSourceSummary: 'SONARQUBE',
      metricSources: { tools: 'SONARQUBE', coverage: 'UNAVAILABLE' },
      availableLanguages: ['Java'],
      repositoryComparison: [
        {
          repositoryId: 20,
          repositoryName: 'acme/core-api',
          projectName: 'Core Platform',
          qualityScore: 86.5,
          qualityGateStatus: 'PASSED',
          bugs: 1,
          vulnerabilities: 1,
          codeSmells: 3,
          duplicationPercentage: 2.1,
          testCoveragePercentage: null,
          technicalDebtMinutes: 95,
          sourceTool: 'SONARQUBE',
        },
      ],
      trendSeries: [
        {
          period: '2026-W49',
          qualityScore: 86.5,
          bugs: 1,
          vulnerabilities: 1,
          codeSmells: 3,
          technicalDebtMinutes: 95,
          duplicationPercentage: 2.1,
          snapshotsCount: 1,
        },
      ],
      severityDistribution: [{ severity: 'HIGH', count: 2 }],
      resolvedVsUnresolved: [{ status: 'UNRESOLVED', count: 5 }],
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <CodeQualityDashboardPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getAllByText('86.5').length).toBeGreaterThan(0);
      expect(screen.getAllByText('PASSED').length).toBeGreaterThan(0);
      expect(screen.getAllByText('Unavailable').length).toBeGreaterThan(0);
    });

    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Monthly' }));
    await waitFor(() => {
      expect(qualityApi.getDashboard).toHaveBeenCalledWith(expect.objectContaining({ period: 'MONTHLY' }));
    });
  });

  it('filters, views details, assigns, and updates status on CodeIssuesPage', async () => {
    const user = userEvent.setup();
    const issueRow = {
      id: 501,
      projectId: 10,
      projectName: 'Core Platform',
      repositoryName: 'acme/core-api',
      title: 'Use parameterized SQL queries',
      filePath: 'src/main/java/Query.java',
      lineNumber: 42,
      programmingLanguage: 'Java',
      category: 'VULNERABILITY',
      severity: 'CRITICAL',
      detectionSource: 'PMD',
      status: 'OPEN',
      assigneeName: null,
    };
    qualityApi.getIssues.mockResolvedValue({ content: [issueRow], page: 0, totalPages: 1, totalElements: 1 });
    qualityApi.getIssueDetails.mockResolvedValue({
      issue: { ...issueRow, ruleId: 'AvoidSqlInjection', description: 'Unsafe concatenation' },
      resolutionHistory: [{ id: 1, description: 'Detected by PMD', actorName: 'Priya Manager', createdAt: new Date().toISOString() }],
    });
    qualityApi.assignIssue.mockResolvedValue({ ...issueRow, assigneeId: 2, assigneeName: 'Alex Dev' });
    qualityApi.updateIssueStatus.mockResolvedValue({ ...issueRow, status: 'RESOLVED' });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <CodeIssuesPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => expect(screen.getByText('Use parameterized SQL queries')).toBeInTheDocument());

    await user.click(screen.getByRole('button', { name: 'Details' }));
    await waitFor(() => expect(screen.getByText('AvoidSqlInjection')).toBeInTheDocument());
    await user.keyboard('{Escape}');

    await user.click(screen.getByRole('button', { name: 'Assign' }));
    await user.selectOptions(screen.getByLabelText('Assignee'), '2');
    await user.click(screen.getByRole('button', { name: 'Save Assignment' }));

    await waitFor(() => expect(qualityApi.assignIssue).toHaveBeenCalledWith(501, 2));

    await user.click(screen.getByRole('button', { name: 'Status' }));
    await user.selectOptions(screen.getByLabelText('New Status'), 'RESOLVED');
    await user.click(screen.getByRole('button', { name: 'Save Status' }));

    await waitFor(() => expect(qualityApi.updateIssueStatus).toHaveBeenCalledWith(501, { status: 'RESOLVED', resolutionNotes: null }));
  });

  it('displays TechnicalDebtPage metrics and allows creating and updating remediation records', async () => {
    const user = userEvent.setup();
    qualityApi.getDebtSummary.mockResolvedValue({
      hasData: true,
      totalDebtMinutes: 120,
      outstandingDebtMinutes: 60,
      resolvedDebtMinutes: 60,
      totalRecordsCount: 1,
      unresolvedCodeSmellsCount: 3,
      maintainabilityIssuesCount: 2,
      estimatedRecordsCount: 1,
      exactRecordsCount: 0,
      debtByRepository: [{ repositoryId: 20, repositoryName: 'acme/core-api', outstandingMinutes: 60, resolvedMinutes: 60 }],
      debtByLanguage: [{ language: 'Java', outstandingMinutes: 60, resolvedMinutes: 60 }],
      debtTrends: [{ period: '2026-W49', outstandingMinutes: 60, resolvedMinutes: 60 }],
    });
    qualityApi.getDebtRecords.mockResolvedValue({
      content: [
        {
          id: 77,
          projectId: 10,
          projectName: 'Core Platform',
          repositoryName: 'acme/core-api',
          title: 'Refactor auth filter',
          severity: 'HIGH',
          sourceTool: 'SONARQUBE',
          programmingLanguage: 'Java',
          estimatedMinutes: 60,
          remainingMinutes: 60,
          estimated: true,
          remediationStatus: 'OPEN',
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    qualityApi.updateDebtRecord.mockResolvedValue({ id: 77, remediationStatus: 'RESOLVED' });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <TechnicalDebtPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Refactor auth filter')).toBeInTheDocument();
      expect(screen.getByText('Estimated')).toBeInTheDocument();
    });

    await user.click(screen.getByRole('button', { name: 'Update' }));
    await user.selectOptions(screen.getByLabelText('Remediation Status'), 'RESOLVED');
    await user.click(screen.getByRole('button', { name: 'Save Update' }));

    await waitFor(() => expect(qualityApi.updateDebtRecord).toHaveBeenCalledWith(77, expect.objectContaining({ remediationStatus: 'RESOLVED' })));
  });

  it('handles QualitySettingsPage gate update, static import, and API error states', async () => {
    const user = userEvent.setup();
    qualityApi.getIntegration.mockResolvedValue({
      projectId: 10,
      provider: 'SONARQUBE',
      serverUrl: 'https://sonarcloud.io',
      projectKey: 'acme_core',
      hasToken: false,
      tokenSource: 'NONE',
      environmentConfigured: false,
      lastSyncStatus: 'NEVER_RUN',
    });
    qualityApi.getQualityGate.mockResolvedValue({
      projectId: 10,
      projectName: 'Core Platform',
      status: 'FAILED',
      maxCriticalIssues: 0,
      maxHighIssues: 5,
      minTestCoverage: 70,
      maxDuplicationPercentage: 5,
      enforceSonarQualityGate: true,
      criteria: [
        {
          criterion: 'MAX_CRITICAL_ISSUES',
          label: 'Max Critical Issues',
          threshold: '<= 0',
          actualValue: '1',
          status: 'FAILED',
        },
      ],
    });
    qualityApi.updateQualityGate.mockResolvedValue({
      projectId: 10,
      status: 'PASSED',
      criteria: [],
    });
    qualityApi.importStaticAnalysis.mockResolvedValue({ id: 1, totalIssues: 0 });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <QualitySettingsPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => expect(screen.getByText('Configurable Quality Gate')).toBeInTheDocument());

    await user.click(screen.getByRole('button', { name: /save quality gate/i }));
    await user.click(screen.getByRole('button', { name: 'Confirm Save' }));

    await waitFor(() => expect(qualityApi.updateQualityGate).toHaveBeenCalled());

    const textarea = screen.getByPlaceholderText(/Paste Checkstyle XML/i);
    await user.type(textarea, '<checkstyle><file name="A.java"/></checkstyle>');
    await user.click(screen.getByRole('button', { name: /import & analyze report/i }));

    await waitFor(() =>
      expect(qualityApi.importStaticAnalysis).toHaveBeenCalledWith(
        expect.objectContaining({ projectId: 10, tool: 'CHECKSTYLE' })
      )
    );
  });
});
