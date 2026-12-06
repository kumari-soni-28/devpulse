import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  Bug,
  CheckCircle2,
  GitBranch,
  GitCommit,
  GitPullRequest,
  HeartPulse,
  RefreshCw,
} from 'lucide-react';
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { dashboardApi, projectApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import { formatRelativeTime } from '../utils/formatters';

export default function DashboardPage() {
  const [projects, setProjects] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [summary, setSummary] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [summaryRes, projRes] = await Promise.all([
        dashboardApi.getSummary(selectedProjectId || undefined),
        projectApi.list({ page: 0, size: 50 }),
      ]);
      setSummary(summaryRes);
      setProjects(projRes.content || []);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load dashboard telemetry'));
    } finally {
      setLoading(false);
    }
  }, [selectedProjectId]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Engineering Command Center</h2>
          <p className="text-xs text-slate-500">
            Live productivity, repository activity, and issue resolution metrics across your workspace.
          </p>
        </div>
        <div className="flex items-center gap-2.5">
          <select
            value={selectedProjectId}
            onChange={(e) => setSelectedProjectId(e.target.value)}
            className="px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg text-slate-700 focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          >
            <option value="">All Projects</option>
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectKey} — {p.name}
              </option>
            ))}
          </select>
          <button
            type="button"
            onClick={loadData}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg text-slate-700 hover:bg-slate-50"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Refresh
          </button>
        </div>
      </div>

      <ErrorBanner message={error} onRetry={loadData} />

      {loading && !summary ? (
        <SectionLoader label="Aggregating engineering metrics..." />
      ) : summary ? (
        <>
          {/* KPI Row */}
          <div className="grid grid-cols-2 lg:grid-cols-6 gap-4">
            <StatCard
              label="Total Repositories"
              value={summary.totalRepositories}
              subtext={`${summary.totalProjects} active project(s)`}
              icon={GitBranch}
              accent="indigo"
            />
            <StatCard
              label="Total Commits"
              value={summary.totalCommits}
              subtext="Synced from Git"
              icon={GitCommit}
              accent="sky"
            />
            <StatCard
              label="Open Pull Requests"
              value={summary.openPullRequests}
              subtext={
                summary.avgPrCycleTimeHours > 0
                  ? `${summary.mergedPullRequests} merged · ${summary.avgPrCycleTimeHours}h avg cycle`
                  : `${summary.mergedPullRequests} merged`
              }
              icon={GitPullRequest}
              accent="violet"
            />
            <StatCard
              label="Open Issues"
              value={summary.openIssues}
              subtext="Requires triage/fix"
              icon={Bug}
              accent="amber"
            />
            <StatCard
              label="Resolved Issues"
              value={summary.resolvedIssues}
              subtext={`${summary.completedTasks}/${summary.totalTasks} tasks done`}
              icon={CheckCircle2}
              accent="emerald"
            />
            <StatCard
              label="Project Health"
              value={`${summary.projectHealthScore}%`}
              subtext={summary.overdueTasks > 0 ? `${summary.overdueTasks} overdue tasks` : 'On schedule'}
              icon={HeartPulse}
              accent={summary.projectHealthScore >= 75 ? 'emerald' : summary.projectHealthScore >= 50 ? 'amber' : 'rose'}
            />
          </div>

          {/* Primary Charts: Weekly Commits & Monthly Repo Activity */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader
                title="Weekly Commits"
                subtitle={
                  summary.weeklyCommits?.some((w) => w.additions > 0 || w.deletions > 0)
                    ? `Last 8 weeks (${summary.weeklyCommits.reduce((s, w) => s + (w.additions || 0), 0)} additions / ${summary.weeklyCommits.reduce((s, w) => s + (w.deletions || 0), 0)} deletions)`
                    : 'Commit cadence over the last 8 weeks'
                }
              />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <AreaChart data={summary.weeklyCommits}>
                    <defs>
                      <linearGradient id="commitGrad" x1="0" y1="0" x2="0" y2="1">
                        <stop offset="5%" stopColor="#4f46e5" stopOpacity={0.22} />
                        <stop offset="95%" stopColor="#4f46e5" stopOpacity={0} />
                      </linearGradient>
                    </defs>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="week" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Area
                      type="monotone"
                      dataKey="commits"
                      name="Commits"
                      stroke="#4f46e5"
                      strokeWidth={2}
                      fillOpacity={1}
                      fill="url(#commitGrad)"
                    />
                  </AreaChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card>
              <CardHeader
                title="Monthly Repository Activity"
                subtitle="Commits, pull requests, and resolved issues (6 months)"
              />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={summary.monthlyRepoActivity}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="month" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Bar dataKey="commits" name="Commits" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="pullRequests" name="Pull Requests" fill="#0ea5e9" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="issuesResolved" name="Issues Resolved" fill="#10b981" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Card>
          </div>

          {/* Secondary Charts: Issue Resolution Trends & Developer Contribution Comparison */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader title="Issue Resolution Trends" subtitle="Issues opened vs resolved weekly" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={summary.issueResolutionTrend}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="period" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Line type="monotone" dataKey="opened" name="Opened" stroke="#f59e0b" strokeWidth={2} dot={{ r: 3 }} />
                    <Line type="monotone" dataKey="resolved" name="Resolved" stroke="#10b981" strokeWidth={2} dot={{ r: 3 }} />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card>
              <CardHeader
                title="Developer Contribution Comparison"
                subtitle="Normalized 0–100 index across PR merges, resolved issues, tasks, commits, diffs, and reviews"
              />
              <div className="p-4 h-72">
                {summary.developerComparison?.length > 0 ? (
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={summary.developerComparison}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                      <XAxis dataKey="username" tick={{ fontSize: 11, fill: '#64748b' }} />
                      <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: '12px' }} />
                      <Bar dataKey="pullRequestsMerged" name="Merged PRs" fill="#8b5cf6" radius={[4, 4, 0, 0]} />
                      <Bar dataKey="issuesResolved" name="Resolved Issues" fill="#10b981" radius={[4, 4, 0, 0]} />
                      <Bar dataKey="tasksCompleted" name="Completed Tasks" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                ) : (
                  <EmptyState
                    icon={Activity}
                    title="No contributor activity yet"
                    description="Sync a GitHub repository or resolve issues and tasks to see contributor comparisons."
                  />
                )}
              </div>
            </Card>
          </div>

          {/* Project Progress + Recent Activity */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
            <Card className="lg:col-span-2">
              <CardHeader
                title="Project Progress & Health"
                subtitle="Task completion and issue backlog per project"
                action={
                  <Link to="/projects" className="text-xs font-semibold text-indigo-600 hover:text-indigo-700">
                    View all projects
                  </Link>
                }
              />
              {summary.projectProgress?.length > 0 ? (
                <div className="p-4 space-y-4">
                  <div className="h-56">
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={summary.projectProgress} layout="vertical">
                        <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                        <XAxis type="number" domain={[0, 100]} tick={{ fontSize: 11, fill: '#64748b' }} />
                        <YAxis dataKey="projectKey" type="category" width={64} tick={{ fontSize: 11, fill: '#334155' }} />
                        <Tooltip />
                        <Legend wrapperStyle={{ fontSize: '12px' }} />
                        <Bar dataKey="completionPercent" name="Completion %" fill="#4f46e5" radius={[0, 4, 4, 0]} />
                        <Bar dataKey="healthScore" name="Health Score %" fill="#10b981" radius={[0, 4, 4, 0]} />
                      </BarChart>
                    </ResponsiveContainer>
                  </div>
                  <div className="divide-y divide-slate-100 border-t border-slate-100 pt-2">
                    {summary.projectProgress.map((proj) => (
                      <div key={proj.projectId} className="py-2.5 flex items-center justify-between gap-4 text-xs">
                        <div className="flex items-center gap-2.5 min-w-0">
                          <span className="font-mono font-semibold text-indigo-600">{proj.projectKey}</span>
                          <Link to={`/projects/${proj.projectId}`} className="font-medium text-slate-900 hover:underline truncate">
                            {proj.name}
                          </Link>
                          <Badge value={proj.status} />
                        </div>
                        <div className="flex items-center gap-4 text-slate-600 shrink-0 tabular-nums">
                          <span>Tasks: {proj.completedTasks}/{proj.totalTasks}</span>
                          <span>Open Issues: {proj.openIssues}</span>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              ) : (
                <EmptyState
                  icon={GitBranch}
                  title="No projects created yet"
                  description="Create your first project to track repositories, issues, and sprint tasks."
                />
              )}
            </Card>

            <Card>
              <CardHeader title="Recent Activity" subtitle="Latest workspace events" />
              {summary.recentActivity?.length > 0 ? (
                <div className="divide-y divide-slate-100 max-h-[420px] overflow-y-auto">
                  {summary.recentActivity.map((item) => (
                    <div key={item.id} className="px-4 py-3 text-xs">
                      <div className="flex items-center justify-between gap-2">
                        <span className="font-semibold text-slate-800">{item.action.replace(/_/g, ' ')}</span>
                        <span className="text-[11px] text-slate-400 shrink-0">{formatRelativeTime(item.createdAt)}</span>
                      </div>
                      <p className="text-slate-600 mt-0.5 leading-relaxed">{item.description}</p>
                      {item.username && <p className="text-[11px] text-slate-400 mt-1">by @{item.username}</p>}
                    </div>
                  ))}
                </div>
              ) : (
                <EmptyState icon={Activity} title="No activity logged" description="Actions across projects will appear here." />
              )}
            </Card>
          </div>
        </>
      ) : null}
    </div>
  );
}
