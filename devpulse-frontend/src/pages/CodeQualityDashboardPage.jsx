import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertOctagon,
  Bug,
  CheckCircle2,
  Clock,
  Copy,
  FileWarning,
  Layers,
  ShieldAlert,
  ShieldCheck,
  SlidersHorizontal,
} from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { projectApi, qualityApi, repositoryApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import Badge from '../components/common/Badge';
import { SectionLoader } from '../components/common/Spinner';
import { formatDateTime } from '../utils/formatters';

const SEVERITY_COLORS = {
  CRITICAL: '#e11d48',
  HIGH: '#d97706',
  MEDIUM: '#0284c7',
  LOW: '#64748b',
  INFORMATIONAL: '#94a3b8',
};

function formatDebtMinutes(minutes) {
  if (minutes === null || minutes === undefined) return 'Unavailable';
  if (minutes === 0) return '0m';
  const hrs = Math.floor(minutes / 60);
  const mins = minutes % 60;
  return hrs > 0 ? `${hrs}h ${mins}m` : `${mins}m`;
}

export default function CodeQualityDashboardPage() {
  const [projects, setProjects] = useState([]);
  const [repositories, setRepositories] = useState([]);
  const [filters, setFilters] = useState({
    projectId: '',
    repositoryId: '',
    language: '',
    severity: '',
    startDate: '',
    endDate: '',
    period: 'WEEKLY',
  });
  const [dashboard, setDashboard] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    Promise.all([
      projectApi.list({ size: 50 }).catch(() => ({ content: [] })),
      repositoryApi.list({ size: 100 }).catch(() => ({ content: [] })),
    ]).then(([projRes, repoRes]) => {
      setProjects(projRes.content || []);
      setRepositories(repoRes.content || []);
    });
  }, []);

  const loadDashboard = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const params = { period: filters.period };
      if (filters.projectId) params.projectId = filters.projectId;
      if (filters.repositoryId) params.repositoryId = filters.repositoryId;
      if (filters.language) params.language = filters.language;
      if (filters.severity) params.severity = filters.severity;
      if (filters.startDate) params.startDate = filters.startDate;
      if (filters.endDate) params.endDate = filters.endDate;
      const data = await qualityApi.getDashboard(params);
      setDashboard(data);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load code quality analytics'));
    } finally {
      setLoading(false);
    }
  }, [filters]);

  useEffect(() => {
    loadDashboard();
  }, [loadDashboard]);

  const updateFilter = (key, value) => {
    setFilters((prev) => ({
      ...prev,
      [key]: value,
      ...(key === 'projectId' ? { repositoryId: '' } : {}),
    }));
  };

  const filteredRepos = filters.projectId
    ? repositories.filter((r) => String(r.projectId) === String(filters.projectId))
    : repositories;

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Code Quality Dashboard</h2>
          <p className="text-xs text-slate-500">
            Static code analysis, SonarQube metrics, technical debt, and configurable quality gates.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="inline-flex rounded-lg border border-slate-200 bg-white p-0.5">
            {['WEEKLY', 'MONTHLY'].map((p) => (
              <button
                key={p}
                type="button"
                onClick={() => updateFilter('period', p)}
                className={`px-3 py-1 text-xs font-medium rounded-md transition-colors ${
                  filters.period === p ? 'bg-indigo-600 text-white' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {p === 'WEEKLY' ? 'Weekly' : 'Monthly'}
              </button>
            ))}
          </div>
          <Link
            to="/quality/settings"
            className="inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border border-slate-200 bg-white text-xs font-medium text-slate-700 hover:bg-slate-50"
          >
            <SlidersHorizontal className="h-3.5 w-3.5" />
            Quality Settings
          </Link>
        </div>
      </div>

      <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-2.5">
        <select
          aria-label="Filter by project"
          value={filters.projectId}
          onChange={(e) => updateFilter('projectId', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Projects</option>
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by repository"
          value={filters.repositoryId}
          onChange={(e) => updateFilter('repositoryId', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Repositories</option>
          {filteredRepos.map((r) => (
            <option key={r.id} value={r.id}>
              {r.fullName}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by language"
          value={filters.language}
          onChange={(e) => updateFilter('language', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Languages</option>
          {(dashboard?.availableLanguages || []).map((lang) => (
            <option key={lang} value={lang}>
              {lang}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by issue severity"
          value={filters.severity}
          onChange={(e) => updateFilter('severity', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Severities</option>
          <option value="CRITICAL">Critical</option>
          <option value="HIGH">High</option>
          <option value="MEDIUM">Medium</option>
          <option value="LOW">Low</option>
          <option value="INFORMATIONAL">Informational</option>
        </select>

        <input
          type="date"
          aria-label="Start date"
          value={filters.startDate}
          onChange={(e) => updateFilter('startDate', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        />

        <input
          type="date"
          aria-label="End date"
          value={filters.endDate}
          onChange={(e) => updateFilter('endDate', e.target.value)}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        />
      </Card>

      <ErrorBanner message={error} onRetry={loadDashboard} />

      {loading ? (
        <SectionLoader label="Loading code quality metrics..." />
      ) : !dashboard?.hasAnalysisData ? (
        <Card>
          <EmptyState
            icon={ShieldCheck}
            title="No Code Quality Analysis Available"
            description="No SonarQube sync or static analysis report (Checkstyle, PMD, SpotBugs, ESLint, OWASP Dependency-Check, CPD) has been recorded for this scope yet."
            action={
              <Link
                to="/quality/settings"
                className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 text-white text-xs font-medium hover:bg-indigo-700"
              >
                Configure SonarQube or Import Report
              </Link>
            }
          />
        </Card>
      ) : (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-3.5">
            <StatCard
              label="Code Quality Score"
              value={dashboard.overallQualityScore != null ? `${dashboard.overallQualityScore}` : 'Not Analyzed'}
              subtext={dashboard.analysisSourceSummary || 'Analyzed sources'}
              icon={ShieldCheck}
              accent="indigo"
            />
            <StatCard
              label="Quality Gate"
              value={<Badge value={dashboard.qualityGateStatus} />}
              subtext={dashboard.lastAnalyzedAt ? `Last run ${formatDateTime(dashboard.lastAnalyzedAt)}` : 'Not evaluated'}
              icon={CheckCircle2}
              accent={dashboard.qualityGateStatus === 'FAILED' ? 'rose' : 'emerald'}
            />
            <StatCard
              label="Total Code Issues"
              value={dashboard.totalCodeIssues ?? 'Unavailable'}
              subtext={`${dashboard.bugsCount ?? 0} bugs · ${dashboard.vulnerabilitiesCount ?? 0} vulns · ${dashboard.codeSmellsCount ?? 0} smells`}
              icon={Bug}
              accent="amber"
            />
            <StatCard
              label="Technical Debt"
              value={formatDebtMinutes(dashboard.technicalDebtMinutes)}
              subtext={`Maintainability: ${dashboard.maintainabilityRating || 'Unavailable'}`}
              icon={Clock}
              accent="violet"
            />
            <StatCard
              label="Coverage & Duplication"
              value={dashboard.testCoveragePercentage != null ? `${dashboard.testCoveragePercentage}%` : 'Unavailable'}
              subtext={
                dashboard.duplicationPercentage != null
                  ? `Duplication: ${dashboard.duplicationPercentage}%`
                  : 'Duplication: Unavailable'
              }
              icon={Copy}
              accent="sky"
            />
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-5 gap-3">
            <Card className="p-3.5">
              <p className="text-[11px] font-medium text-slate-500">Bugs</p>
              <p className="text-lg font-semibold text-slate-900 mt-0.5 tabular-nums">{dashboard.bugsCount ?? 'N/A'}</p>
            </Card>
            <Card className="p-3.5">
              <p className="text-[11px] font-medium text-slate-500">Vulnerabilities</p>
              <p className="text-lg font-semibold text-slate-900 mt-0.5 tabular-nums">
                {dashboard.vulnerabilitiesCount ?? 'N/A'}
              </p>
            </Card>
            <Card className="p-3.5">
              <p className="text-[11px] font-medium text-slate-500">Code Smells</p>
              <p className="text-lg font-semibold text-slate-900 mt-0.5 tabular-nums">{dashboard.codeSmellsCount ?? 'N/A'}</p>
            </Card>
            <Card className="p-3.5">
              <p className="text-[11px] font-medium text-slate-500">Reliability / Security</p>
              <div className="flex items-center gap-1.5 mt-1">
                <Badge value={dashboard.reliabilityRating || 'N/A'}>Rel: {dashboard.reliabilityRating || 'N/A'}</Badge>
                <Badge value={dashboard.securityRating || 'N/A'}>Sec: {dashboard.securityRating || 'N/A'}</Badge>
              </div>
            </Card>
            <Card className="p-3.5">
              <p className="text-[11px] font-medium text-slate-500">Duplicated Lines</p>
              <p className="text-lg font-semibold text-slate-900 mt-0.5 tabular-nums">
                {dashboard.duplicatedLines ?? 'Unavailable'}
              </p>
            </Card>
          </div>

          {dashboard.trendSeries?.length > 0 && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              <Card>
                <CardHeader
                  title="Quality Score Over Time"
                  subtitle={`${filters.period === 'MONTHLY' ? 'Monthly' : 'Weekly'} historical snapshots`}
                />
                <div className="p-4 h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={dashboard.trendSeries}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="period" tick={{ fontSize: 11 }} />
                      <YAxis domain={[0, 100]} tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <Line type="monotone" dataKey="qualityScore" name="Quality Score" stroke="#4f46e5" strokeWidth={2} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </Card>

              <Card>
                <CardHeader
                  title="Bugs, Vulnerabilities & Code Smells Trend"
                  subtitle="Observed findings across recorded snapshots"
                />
                <div className="p-4 h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={dashboard.trendSeries}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="period" tick={{ fontSize: 11 }} />
                      <YAxis tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: 11 }} />
                      <Line type="monotone" dataKey="bugs" name="Bugs" stroke="#e11d48" strokeWidth={2} />
                      <Line type="monotone" dataKey="vulnerabilities" name="Vulnerabilities" stroke="#d97706" strokeWidth={2} />
                      <Line type="monotone" dataKey="codeSmells" name="Code Smells" stroke="#0284c7" strokeWidth={2} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </Card>

              <Card>
                <CardHeader
                  title="Technical Debt & Duplication Trend"
                  subtitle="Debt minutes and duplication % when reported"
                />
                <div className="p-4 h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <LineChart data={dashboard.trendSeries}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="period" tick={{ fontSize: 11 }} />
                      <YAxis tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: 11 }} />
                      <Line type="monotone" dataKey="technicalDebtMinutes" name="Debt (min)" stroke="#7c3aed" strokeWidth={2} />
                      <Line type="monotone" dataKey="duplicationPercentage" name="Duplication (%)" stroke="#0ea5e9" strokeWidth={2} />
                    </LineChart>
                  </ResponsiveContainer>
                </div>
              </Card>

              <Card>
                <CardHeader title="Severity & Resolution Breakdown" subtitle="Distribution across analyzed issues" />
                <div className="p-4 grid grid-cols-1 sm:grid-cols-2 gap-3 h-64">
                  <ResponsiveContainer width="100%" height="100%">
                    <PieChart>
                      <Pie
                        data={(dashboard.severityDistribution || []).filter((s) => s.count > 0)}
                        dataKey="count"
                        nameKey="severity"
                        innerRadius={38}
                        outerRadius={68}
                        paddingAngle={2}
                      >
                        {(dashboard.severityDistribution || [])
                          .filter((s) => s.count > 0)
                          .map((entry) => (
                            <Cell key={entry.severity} fill={SEVERITY_COLORS[entry.severity] || '#64748b'} />
                          ))}
                      </Pie>
                      <Tooltip />
                    </PieChart>
                  </ResponsiveContainer>
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={dashboard.resolvedVsUnresolved || []}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="status" tick={{ fontSize: 11 }} />
                      <YAxis tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <Bar dataKey="count" name="Issues" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                </div>
              </Card>
            </div>
          )}

          <Card>
            <CardHeader
              title="Repository-Wise Quality Comparison"
              subtitle="Latest recorded metrics per repository (unavailable metrics shown explicitly)"
              action={
                <Link to="/quality/issues" className="text-xs font-medium text-indigo-600 hover:text-indigo-700">
                  Manage Code Issues →
                </Link>
              }
            />
            {dashboard.repositoryComparison?.length ? (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 text-slate-500 border-b border-slate-100">
                    <tr>
                      <th className="px-4 py-2.5 font-medium">Repository</th>
                      <th className="px-4 py-2.5 font-medium">Source</th>
                      <th className="px-4 py-2.5 font-medium">Score</th>
                      <th className="px-4 py-2.5 font-medium">Gate</th>
                      <th className="px-4 py-2.5 font-medium">Bugs / Vulns / Smells</th>
                      <th className="px-4 py-2.5 font-medium">Duplication</th>
                      <th className="px-4 py-2.5 font-medium">Coverage</th>
                      <th className="px-4 py-2.5 font-medium">Debt</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {dashboard.repositoryComparison.map((repo) => (
                      <tr key={repo.repositoryId} className="hover:bg-slate-50/70">
                        <td className="px-4 py-3 font-medium text-slate-900">
                          <div>{repo.repositoryName}</div>
                          <div className="text-[11px] text-slate-400">{repo.projectName}</div>
                        </td>
                        <td className="px-4 py-3">
                          <Badge>{repo.sourceTool}</Badge>
                        </td>
                        <td className="px-4 py-3 font-semibold tabular-nums">
                          {repo.qualityScore != null ? repo.qualityScore : 'N/A'}
                        </td>
                        <td className="px-4 py-3">
                          <Badge value={repo.qualityGateStatus} />
                        </td>
                        <td className="px-4 py-3 tabular-nums text-slate-700">
                          {repo.bugs} / {repo.vulnerabilities} / {repo.codeSmells}
                        </td>
                        <td className="px-4 py-3 tabular-nums">
                          {repo.duplicationPercentage != null ? `${repo.duplicationPercentage}%` : 'Unavailable'}
                        </td>
                        <td className="px-4 py-3 tabular-nums">
                          {repo.testCoveragePercentage != null ? `${repo.testCoveragePercentage}%` : 'Unavailable'}
                        </td>
                        <td className="px-4 py-3 tabular-nums">{formatDebtMinutes(repo.technicalDebtMinutes)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <EmptyState
                icon={Layers}
                title="No Repository-Specific Snapshots"
                description="Project-level analysis metrics are active above; map or import repository-level reports to compare repositories side-by-side."
              />
            )}
          </Card>

          <Card className="p-4">
            <div className="flex flex-wrap items-center gap-4 text-xs text-slate-600">
              <span className="font-semibold text-slate-800 flex items-center gap-1.5">
                <FileWarning className="h-4 w-4 text-indigo-600" />
                Metric Provenance:
              </span>
              {Object.entries(dashboard.metricSources || {}).map(([metric, src]) => (
                <span key={metric} className="inline-flex items-center gap-1">
                  <span className="capitalize text-slate-500">{metric}:</span>
                  <Badge>{src}</Badge>
                </span>
              ))}
            </div>
          </Card>
        </>
      )}
    </div>
  );
}
