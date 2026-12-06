import { useCallback, useEffect, useState } from 'react';
import { CheckCircle2, FileUp, Lock, RefreshCw, ShieldCheck, Sliders } from 'lucide-react';
import { projectApi, qualityApi, repositoryApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import { SectionLoader } from '../components/common/Spinner';
import { formatDateTime } from '../utils/formatters';

const STATIC_TOOLS = [
  { value: 'CHECKSTYLE', label: 'Checkstyle (XML)' },
  { value: 'PMD', label: 'PMD (XML)' },
  { value: 'SPOTBUGS', label: 'SpotBugs (XML)' },
  { value: 'OWASP_DEPENDENCY_CHECK', label: 'OWASP Dependency-Check (JSON)' },
  { value: 'ESLINT', label: 'ESLint (JSON)' },
  { value: 'CPD', label: 'PMD CPD Duplication (XML)' },
];

export default function QualitySettingsPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [projects, setProjects] = useState([]);
  const [repositories, setRepositories] = useState([]);
  const [projectId, setProjectId] = useState('');

  const [integration, setIntegration] = useState(null);
  const [gateStatus, setGateStatus] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [sonarForm, setSonarForm] = useState({
    provider: 'SONARQUBE',
    serverUrl: '',
    projectKey: '',
    organization: '',
    branchName: '',
    token: '',
    clearToken: false,
    autoSyncEnabled: false,
    enabled: true,
  });

  const [gateForm, setGateForm] = useState({
    maxCriticalIssues: '0',
    maxHighIssues: '5',
    minTestCoverage: '70',
    maxDuplicationPercentage: '5',
    maxTechnicalDebtMinutes: '',
    enforceSonarQualityGate: true,
  });

  const [importForm, setImportForm] = useState({
    repositoryId: '',
    tool: 'CHECKSTYLE',
    language: '',
    linesOfCode: '',
    reportContent: '',
  });

  const [confirmAction, setConfirmAction] = useState(null);
  const [submitting, setSubmitting] = useState(false);
  const [syncing, setSyncing] = useState(false);

  useEffect(() => {
    Promise.all([
      projectApi.list({ size: 50 }).catch(() => ({ content: [] })),
      repositoryApi.list({ size: 100 }).catch(() => ({ content: [] })),
    ]).then(([projRes, repoRes]) => {
      const projList = projRes.content || [];
      setProjects(projList);
      setRepositories(repoRes.content || []);
      if (projList.length > 0) {
        setProjectId(String(projList[0].id));
      } else {
        setLoading(false);
      }
    });
  }, []);

  const loadProjectSettings = useCallback(async () => {
    if (!projectId) return;
    setLoading(true);
    setError('');
    try {
      const [intRes, gateRes] = await Promise.all([
        qualityApi.getIntegration(projectId),
        qualityApi.getQualityGate(projectId),
      ]);
      setIntegration(intRes);
      setSonarForm({
        provider: intRes.provider || 'SONARQUBE',
        serverUrl: intRes.serverUrl || '',
        projectKey: intRes.projectKey || '',
        organization: intRes.organization || '',
        branchName: intRes.branchName || '',
        token: '',
        clearToken: false,
        autoSyncEnabled: Boolean(intRes.autoSyncEnabled),
        enabled: intRes.enabled !== false,
      });

      setGateStatus(gateRes);
      setGateForm({
        maxCriticalIssues: gateRes.maxCriticalIssues != null ? String(gateRes.maxCriticalIssues) : '',
        maxHighIssues: gateRes.maxHighIssues != null ? String(gateRes.maxHighIssues) : '',
        minTestCoverage: gateRes.minTestCoverage != null ? String(gateRes.minTestCoverage) : '',
        maxDuplicationPercentage: gateRes.maxDuplicationPercentage != null ? String(gateRes.maxDuplicationPercentage) : '',
        maxTechnicalDebtMinutes: gateRes.maxTechnicalDebtMinutes != null ? String(gateRes.maxTechnicalDebtMinutes) : '',
        enforceSonarQualityGate: Boolean(gateRes.enforceSonarQualityGate),
      });
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load code quality settings'));
    } finally {
      setLoading(false);
    }
  }, [projectId]);

  useEffect(() => {
    loadProjectSettings();
  }, [loadProjectSettings]);

  const executeSonarSave = async () => {
    setSubmitting(true);
    try {
      const saved = await qualityApi.configureIntegration(projectId, {
        ...sonarForm,
        serverUrl: sonarForm.serverUrl.trim() || null,
        projectKey: sonarForm.projectKey.trim(),
        organization: sonarForm.organization.trim() || null,
        branchName: sonarForm.branchName.trim() || null,
        token: sonarForm.token.trim() || null,
      });
      setIntegration(saved);
      setSonarForm((prev) => ({ ...prev, token: '', clearToken: false }));
      toast.success('Saved SonarQube integration configuration');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to save SonarQube configuration'));
    } finally {
      setSubmitting(false);
      setConfirmAction(null);
    }
  };

  const executeGateSave = async () => {
    setSubmitting(true);
    try {
      const saved = await qualityApi.updateQualityGate(projectId, {
        maxCriticalIssues: gateForm.maxCriticalIssues !== '' ? Number(gateForm.maxCriticalIssues) : null,
        maxHighIssues: gateForm.maxHighIssues !== '' ? Number(gateForm.maxHighIssues) : null,
        minTestCoverage: gateForm.minTestCoverage !== '' ? Number(gateForm.minTestCoverage) : null,
        maxDuplicationPercentage:
          gateForm.maxDuplicationPercentage !== '' ? Number(gateForm.maxDuplicationPercentage) : null,
        maxTechnicalDebtMinutes:
          gateForm.maxTechnicalDebtMinutes !== '' ? Number(gateForm.maxTechnicalDebtMinutes) : null,
        enforceSonarQualityGate: gateForm.enforceSonarQualityGate,
      });
      setGateStatus(saved);
      toast.success('Updated quality gate thresholds');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update quality gate configuration'));
    } finally {
      setSubmitting(false);
      setConfirmAction(null);
    }
  };

  const handleSyncNow = async () => {
    setSyncing(true);
    try {
      const res = await qualityApi.syncSonarQube(projectId);
      setIntegration(res);
      toast.success('Synchronized SonarQube analysis');
      loadProjectSettings();
    } catch (err) {
      toast.error(getErrorMessage(err, 'SonarQube synchronization failed'));
      loadProjectSettings();
    } finally {
      setSyncing(false);
    }
  };

  const handleImportSubmit = async (e) => {
    e.preventDefault();
    if (!importForm.reportContent.trim()) {
      toast.error('Paste or upload a valid static analysis report');
      return;
    }
    setSubmitting(true);
    try {
      await qualityApi.importStaticAnalysis({
        projectId: Number(projectId),
        repositoryId: importForm.repositoryId ? Number(importForm.repositoryId) : null,
        tool: importForm.tool,
        language: importForm.language.trim() || null,
        linesOfCode: importForm.linesOfCode !== '' ? Number(importForm.linesOfCode) : null,
        reportContent: importForm.reportContent,
      });
      toast.success(`Imported ${importForm.tool} report successfully`);
      setImportForm((prev) => ({ ...prev, reportContent: '' }));
      loadProjectSettings();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to import static analysis report'));
    } finally {
      setSubmitting(false);
    }
  };

  const handleReportFileUpload = (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      setImportForm((prev) => ({ ...prev, reportContent: String(reader.result || '') }));
    };
    reader.readAsText(file);
  };

  const projectRepos = repositories.filter((r) => String(r.projectId) === String(projectId));

  if (projects.length === 0 && !loading) {
    return (
      <Card>
        <EmptyState
          icon={Sliders}
          title="No Accessible Projects"
          description="You must belong to or manage at least one project to configure or view quality gates and analyzers."
        />
      </Card>
    );
  }

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Quality Settings & Analyzer Integrations</h2>
          <p className="text-xs text-slate-500">
            Configure optional SonarQube/SonarCloud sync, ingest CI static analysis reports, and manage quality gates.
          </p>
        </div>
        <select
          aria-label="Select Project"
          value={projectId}
          onChange={(e) => setProjectId(e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name} ({p.projectKey})
            </option>
          ))}
        </select>
      </div>

      <ErrorBanner message={error} onRetry={loadProjectSettings} />

      {loading ? (
        <SectionLoader label="Loading quality configuration..." />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
          {/* SonarQube / SonarCloud Configuration */}
          <Card>
            <CardHeader
              title="SonarQube / SonarCloud Integration"
              subtitle="Optional external analysis connection (tokens are encrypted server-side and never returned)"
              action={integration && <Badge value={integration.lastSyncStatus} />}
            />
            <div className="p-5 space-y-4 text-xs">
              <div className="p-3 rounded-lg bg-slate-50 border border-slate-200 space-y-1 text-slate-600">
                <p>
                  <span className="font-semibold text-slate-800">Environment fallback:</span>{' '}
                  {integration?.environmentConfigured ? 'Configured via SONARQUBE_URL / SONARQUBE_TOKEN' : 'Not configured in environment'}
                </p>
                <p>
                  <span className="font-semibold text-slate-800">Token status:</span>{' '}
                  {integration?.hasToken ? `Configured (${integration.tokenSource})` : 'No token configured'}
                </p>
                <p>
                  <span className="font-semibold text-slate-800">Last successful analysis:</span>{' '}
                  {integration?.lastSuccessfulAnalysisAt ? formatDateTime(integration.lastSuccessfulAnalysisAt) : 'Never'}
                </p>
                {integration?.lastSyncError && (
                  <p className="text-rose-700 font-medium">Last sync error: {integration.lastSyncError}</p>
                )}
              </div>

              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  setConfirmAction('SONAR');
                }}
                className="space-y-3"
              >
                <div className="grid grid-cols-2 gap-2.5">
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Provider</label>
                    <select
                      disabled={!canManage}
                      value={sonarForm.provider}
                      onChange={(e) => setSonarForm((p) => ({ ...p, provider: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white disabled:bg-slate-50"
                    >
                      <option value="SONARQUBE">SonarQube</option>
                      <option value="SONARCLOUD">SonarCloud</option>
                    </select>
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Project Key</label>
                    <input
                      type="text"
                      required
                      disabled={!canManage}
                      value={sonarForm.projectKey}
                      onChange={(e) => setSonarForm((p) => ({ ...p, projectKey: e.target.value }))}
                      placeholder="org_repo-key"
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div>
                  <label className="block font-medium text-slate-700 mb-1">Server URL</label>
                  <input
                    type="url"
                    disabled={!canManage}
                    value={sonarForm.serverUrl}
                    onChange={(e) => setSonarForm((p) => ({ ...p, serverUrl: e.target.value }))}
                    placeholder="https://sonarcloud.io or https://sonar.example.com"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                  />
                </div>

                <div className="grid grid-cols-2 gap-2.5">
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Organization (Optional)</label>
                    <input
                      type="text"
                      disabled={!canManage}
                      value={sonarForm.organization}
                      onChange={(e) => setSonarForm((p) => ({ ...p, organization: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Branch (Optional)</label>
                    <input
                      type="text"
                      disabled={!canManage}
                      value={sonarForm.branchName}
                      onChange={(e) => setSonarForm((p) => ({ ...p, branchName: e.target.value }))}
                      placeholder="main"
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                {canManage && (
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">
                      API Token (Optional — overrides env SONARQUBE_TOKEN)
                    </label>
                    <input
                      type="password"
                      autoComplete="off"
                      value={sonarForm.token}
                      onChange={(e) => setSonarForm((p) => ({ ...p, token: e.target.value }))}
                      placeholder={integration?.hasToken ? 'Leave blank to keep existing token' : 'Enter Sonar token'}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200"
                    />
                  </div>
                )}

                <div className="flex items-center gap-4">
                  <label className="inline-flex items-center gap-1.5 text-slate-700">
                    <input
                      type="checkbox"
                      disabled={!canManage}
                      checked={sonarForm.autoSyncEnabled}
                      onChange={(e) => setSonarForm((p) => ({ ...p, autoSyncEnabled: e.target.checked }))}
                    />
                    Auto-sync periodically
                  </label>
                  <label className="inline-flex items-center gap-1.5 text-slate-700">
                    <input
                      type="checkbox"
                      disabled={!canManage}
                      checked={sonarForm.enabled}
                      onChange={(e) => setSonarForm((p) => ({ ...p, enabled: e.target.checked }))}
                    />
                    Integration enabled
                  </label>
                </div>

                {canManage ? (
                  <div className="flex flex-wrap gap-2 pt-2">
                    <button
                      type="submit"
                      disabled={submitting}
                      className="px-3.5 py-2 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700"
                    >
                      Save SonarQube Mapping
                    </button>
                    <button
                      type="button"
                      disabled={syncing || !integration?.projectKey}
                      onClick={handleSyncNow}
                      className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-slate-200 bg-white text-slate-700 font-medium hover:bg-slate-50 disabled:opacity-50"
                    >
                      <RefreshCw className={`h-3.5 w-3.5 ${syncing ? 'animate-spin' : ''}`} />
                      {syncing ? 'Syncing...' : 'Sync Now'}
                    </button>
                  </div>
                ) : (
                  <p className="text-[11px] text-slate-500 flex items-center gap-1">
                    <Lock className="h-3.5 w-3.5" /> Only Admin or Project Manager can modify SonarQube settings.
                  </p>
                )}
              </form>
            </div>
          </Card>

          {/* Quality Gate Configuration */}
          <Card>
            <CardHeader
              title="Configurable Quality Gate"
              subtitle="Threshold monitoring against latest project snapshots & open code issues"
              action={gateStatus && <Badge value={gateStatus.status} />}
            />
            <div className="p-5 space-y-4 text-xs">
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  setConfirmAction('GATE');
                }}
                className="space-y-3"
              >
                <div className="grid grid-cols-2 gap-2.5">
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Max Critical Issues</label>
                    <input
                      type="number"
                      min="0"
                      disabled={!canManage}
                      value={gateForm.maxCriticalIssues}
                      onChange={(e) => setGateForm((p) => ({ ...p, maxCriticalIssues: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Max High Issues</label>
                    <input
                      type="number"
                      min="0"
                      disabled={!canManage}
                      value={gateForm.maxHighIssues}
                      onChange={(e) => setGateForm((p) => ({ ...p, maxHighIssues: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Min Test Coverage (%)</label>
                    <input
                      type="number"
                      step="0.1"
                      min="0"
                      max="100"
                      disabled={!canManage}
                      value={gateForm.minTestCoverage}
                      onChange={(e) => setGateForm((p) => ({ ...p, minTestCoverage: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Max Duplication (%)</label>
                    <input
                      type="number"
                      step="0.1"
                      min="0"
                      max="100"
                      disabled={!canManage}
                      value={gateForm.maxDuplicationPercentage}
                      onChange={(e) => setGateForm((p) => ({ ...p, maxDuplicationPercentage: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                    />
                  </div>
                </div>

                <div>
                  <label className="block font-medium text-slate-700 mb-1">Max Technical Debt Budget (minutes)</label>
                  <input
                    type="number"
                    min="0"
                    disabled={!canManage}
                    value={gateForm.maxTechnicalDebtMinutes}
                    onChange={(e) => setGateForm((p) => ({ ...p, maxTechnicalDebtMinutes: e.target.value }))}
                    placeholder="Optional threshold"
                    className="w-full px-3 py-2 rounded-lg border border-slate-200 disabled:bg-slate-50"
                  />
                </div>

                <label className="inline-flex items-center gap-1.5 text-slate-700">
                  <input
                    type="checkbox"
                    disabled={!canManage}
                    checked={gateForm.enforceSonarQualityGate}
                    onChange={(e) => setGateForm((p) => ({ ...p, enforceSonarQualityGate: e.target.checked }))}
                  />
                  Include external SonarQube Quality Gate verdict
                </label>

                {canManage ? (
                  <div>
                    <button
                      type="submit"
                      disabled={submitting}
                      className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700"
                    >
                      <ShieldCheck className="h-3.5 w-3.5" />
                      Save Quality Gate
                    </button>
                  </div>
                ) : (
                  <p className="text-[11px] text-slate-500 flex items-center gap-1">
                    <Lock className="h-3.5 w-3.5" /> View-only access for developers.
                  </p>
                )}
              </form>

              {gateStatus?.criteria?.length > 0 && (
                <div className="border-t border-slate-100 pt-3 space-y-1.5">
                  <p className="font-semibold text-slate-800">Current Gate Evaluation</p>
                  {gateStatus.criteria.map((c) => (
                    <div key={c.criterion} className="flex items-center justify-between py-1 border-b border-slate-50">
                      <div>
                        <span className="font-medium text-slate-800">{c.label}</span>
                        <span className="text-slate-400 ml-1.5">({c.threshold})</span>
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="text-slate-700 tabular-nums">{c.actualValue}</span>
                        <Badge value={c.status} />
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </Card>

          {/* CI Static Analysis Report Ingestion */}
          {canManage && (
            <Card className="lg:col-span-2">
              <CardHeader
                title="Import Static Code Analysis Report"
                subtitle="Ingest real XML/JSON output produced by Checkstyle, PMD, SpotBugs, OWASP Dependency-Check, ESLint, or PMD CPD"
              />
              <form onSubmit={handleImportSubmit} className="p-5 space-y-3 text-xs">
                <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Tool Format</label>
                    <select
                      aria-label="Static Analysis Tool"
                      value={importForm.tool}
                      onChange={(e) => setImportForm((p) => ({ ...p, tool: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
                    >
                      {STATIC_TOOLS.map((t) => (
                        <option key={t.value} value={t.value}>
                          {t.label}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Repository (Optional)</label>
                    <select
                      aria-label="Import Repository"
                      value={importForm.repositoryId}
                      onChange={(e) => setImportForm((p) => ({ ...p, repositoryId: e.target.value }))}
                      className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
                    >
                      <option value="">Project-level</option>
                      {projectRepos.map((r) => (
                        <option key={r.id} value={r.id}>
                          {r.fullName}
                        </option>
                      ))}
                    </select>
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Language Override (Optional)</label>
                    <input
                      type="text"
                      value={importForm.language}
                      onChange={(e) => setImportForm((p) => ({ ...p, language: e.target.value }))}
                      placeholder="Auto-detected if blank"
                      className="w-full px-3 py-2 rounded-lg border border-slate-200"
                    />
                  </div>
                  <div>
                    <label className="block font-medium text-slate-700 mb-1">Lines of Code (Optional for CPD %)</label>
                    <input
                      type="number"
                      min="1"
                      value={importForm.linesOfCode}
                      onChange={(e) => setImportForm((p) => ({ ...p, linesOfCode: e.target.value }))}
                      placeholder="e.g. 5000"
                      className="w-full px-3 py-2 rounded-lg border border-slate-200"
                    />
                  </div>
                </div>

                <div className="flex items-center justify-between">
                  <label className="font-medium text-slate-700">Report XML / JSON Content</label>
                  <label className="inline-flex items-center gap-1.5 text-indigo-600 font-medium cursor-pointer hover:text-indigo-700">
                    <FileUp className="h-3.5 w-3.5" />
                    Load Report File
                    <input type="file" accept=".xml,.json" onChange={handleReportFileUpload} className="hidden" />
                  </label>
                </div>

                <textarea
                  rows={5}
                  value={importForm.reportContent}
                  onChange={(e) => setImportForm((p) => ({ ...p, reportContent: e.target.value }))}
                  placeholder="Paste Checkstyle XML, PMD XML, SpotBugs XML, OWASP Dependency-Check JSON, ESLint JSON, or CPD XML..."
                  className="w-full px-3 py-2 rounded-lg border border-slate-200 font-mono text-[11px]"
                />

                <div className="flex justify-end">
                  <button
                    type="submit"
                    disabled={submitting}
                    className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700 disabled:opacity-60"
                  >
                    <CheckCircle2 className="h-3.5 w-3.5" />
                    Import & Analyze Report
                  </button>
                </div>
              </form>
            </Card>
          )}
        </div>
      )}

      <Modal
        open={Boolean(confirmAction)}
        onClose={() => setConfirmAction(null)}
        title={confirmAction === 'SONAR' ? 'Confirm SonarQube Configuration' : 'Confirm Quality Gate Update'}
      >
        <div className="space-y-4 text-xs">
          <p className="text-slate-600">
            {confirmAction === 'SONAR'
              ? 'Save SonarQube/SonarCloud mapping for this project? Any supplied token will be encrypted at rest.'
              : 'Update project quality gate thresholds? This change will be recorded in the audit log.'}
          </p>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setConfirmAction(null)} className="px-3 py-1.5 rounded-lg border border-slate-200">
              Cancel
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={confirmAction === 'SONAR' ? executeSonarSave : executeGateSave}
              className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              Confirm Save
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
