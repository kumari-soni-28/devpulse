import { useCallback, useEffect, useState } from 'react';
import { Award, GitMerge, ShieldCheck, Timer } from 'lucide-react';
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
import { analyticsApi, projectApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import { formatRelativeTime } from '../utils/formatters';

export default function AnalyticsPage() {
  const [projects, setProjects] = useState([]);
  const [projectId, setProjectId] = useState('');
  const [days, setDays] = useState(30);
  const [analytics, setAnalytics] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadAnalytics = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [res, projRes] = await Promise.all([
        analyticsApi.getDeveloperAnalytics({ projectId: projectId || undefined, days }),
        projectApi.list({ page: 0, size: 50 }),
      ]);
      setAnalytics(res);
      setProjects(projRes.content || []);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load developer analytics'));
    } finally {
      setLoading(false);
    }
  }, [projectId, days]);

  useEffect(() => {
    loadAnalytics();
  }, [loadAnalytics]);

  const devs = analytics?.developers || [];
  const totalMergedPrs = devs.reduce((sum, d) => sum + d.pullRequestsMerged, 0);
  const totalResolved = devs.reduce((sum, d) => sum + d.issuesResolved, 0);
  const avgScore = devs.length > 0 ? Math.round(devs.reduce((sum, d) => sum + d.productivityScore, 0) / devs.length) : 0;

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Advanced Engineering Analytics</h2>
          <p className="text-xs text-slate-500">
            Weekly/monthly commits, PR merge velocity, issue resolution latency, project progress, and multi-factor developer metrics.
          </p>
        </div>
        <div className="flex items-center gap-2.5">
          <select
            value={projectId}
            onChange={(e) => setProjectId(e.target.value)}
            className="px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg"
          >
            <option value="">All Projects</option>
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectKey} — {p.name}
              </option>
            ))}
          </select>
          <select
            value={days}
            onChange={(e) => setDays(Number(e.target.value))}
            className="px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg"
          >
            <option value={14}>Last 14 days</option>
            <option value={30}>Last 30 days</option>
            <option value={90}>Last 90 days</option>
          </select>
        </div>
      </div>

      <ErrorBanner message={error} onRetry={loadAnalytics} />

      {loading && !analytics ? (
        <SectionLoader label="Computing engineering analytics..." />
      ) : analytics ? (
        <>
          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            <StatCard label="Avg Engineering Index" value={`${avgScore} / 100`} subtext="Weighted quality + delivery" icon={Award} accent="indigo" />
            <StatCard label="Merged Pull Requests" value={totalMergedPrs} subtext={`Last ${analytics.windowDays} days`} icon={GitMerge} accent="violet" />
            <StatCard label="Issues Resolved" value={totalResolved} subtext="Bugs & quality fixes" icon={ShieldCheck} accent="emerald" />
            <StatCard
              label="Avg Issue Resolution"
              value={`${analytics.avgIssueResolutionHours ?? 0}h`}
              subtext="Mean resolution time"
              icon={Timer}
              accent="sky"
            />
          </div>

          {/* Weekly & Monthly Commits */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader title="Weekly Commits" subtitle="Last 8 weeks commit velocity" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <AreaChart data={analytics.weeklyCommits || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="week" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Area type="monotone" dataKey="commits" name="Weekly Commits" stroke="#4f46e5" fill="#e0e7ff" strokeWidth={2} />
                  </AreaChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card>
              <CardHeader title="Monthly Commits & PRs" subtitle="6-month repository cadence" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={analytics.monthlyCommits || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="month" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Bar dataKey="commits" name="Commits" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="pullRequests" name="Pull Requests" fill="#0ea5e9" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Card>
          </div>

          {/* PR Merge Trends & Issue Resolution Trends */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader title="Pull Request Merge Trends" subtitle="Opened, merged, and closed PRs by week" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={analytics.prMergeTrends || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="period" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Line type="monotone" dataKey="opened" name="Opened" stroke="#0ea5e9" strokeWidth={2} />
                    <Line type="monotone" dataKey="merged" name="Merged" stroke="#8b5cf6" strokeWidth={2} />
                    <Line type="monotone" dataKey="closed" name="Closed" stroke="#94a3b8" strokeWidth={2} />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card>
              <CardHeader title="Issue Resolution Trends" subtitle="Issues opened vs resolved and average resolution hours" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={analytics.issueResolutionTrends || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="period" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Line type="monotone" dataKey="opened" name="Opened" stroke="#f59e0b" strokeWidth={2} />
                    <Line type="monotone" dataKey="resolved" name="Resolved" stroke="#10b981" strokeWidth={2} />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            </Card>
          </div>

          {/* Project Progress Comparison & Developer Contribution */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader title="Project Progress Comparison" subtitle="Task completion % vs Smart Health Score" />
              <div className="p-4 h-72">
                {(analytics.projectComparison || []).length > 0 ? (
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={analytics.projectComparison}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                      <XAxis dataKey="projectKey" tick={{ fontSize: 11, fill: '#64748b' }} />
                      <YAxis domain={[0, 100]} tick={{ fontSize: 11, fill: '#64748b' }} />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: '12px' }} />
                      <Bar dataKey="completionPercent" name="Completion %" fill="#4f46e5" radius={[4, 4, 0, 0]} />
                      <Bar dataKey="healthScore" name="Health Score" fill="#10b981" radius={[4, 4, 0, 0]} />
                    </BarChart>
                  </ResponsiveContainer>
                ) : (
                  <EmptyState title="No project comparison data" />
                )}
              </div>
            </Card>

            <Card>
              <CardHeader title="Developer Contribution Trends" subtitle="Daily commits, pull requests, and issue resolutions (14d)" />
              <div className="p-4 h-72">
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={analytics.commitTrend || []}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="date" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Line type="monotone" dataKey="commits" name="Commits" stroke="#4f46e5" strokeWidth={2} />
                    <Line type="monotone" dataKey="pullRequests" name="Pull Requests" stroke="#8b5cf6" strokeWidth={2} />
                    <Line type="monotone" dataKey="resolvedIssues" name="Resolved Issues" stroke="#10b981" strokeWidth={2} />
                  </LineChart>
                </ResponsiveContainer>
              </div>
            </Card>
          </div>

          {/* Repository Activity History */}
          <Card>
            <CardHeader title="Repository Activity History" subtitle="Live commit, PR, issue, and sync metrics per connected repository" />
            {(analytics.repositoryActivityHistory || []).length === 0 ? (
              <EmptyState title="No repositories connected yet" />
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse">
                  <thead>
                    <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                      <th className="px-4 py-3">Repository</th>
                      <th className="px-4 py-3">Project</th>
                      <th className="px-4 py-3">Language</th>
                      <th className="px-4 py-3">Commits</th>
                      <th className="px-4 py-3">PRs (Merged)</th>
                      <th className="px-4 py-3">Issues</th>
                      <th className="px-4 py-3">Sync Status</th>
                      <th className="px-4 py-3">Last Synced</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-sm">
                    {analytics.repositoryActivityHistory.map((r) => (
                      <tr key={r.repositoryId} className="hover:bg-slate-50">
                        <td className="px-4 py-3 font-medium text-slate-900">{r.fullName}</td>
                        <td className="px-4 py-3 font-mono text-xs text-indigo-600">{r.projectKey}</td>
                        <td className="px-4 py-3 text-xs text-slate-600">{r.primaryLanguage || '—'}</td>
                        <td className="px-4 py-3 text-xs tabular-nums">{r.commitsCount}</td>
                        <td className="px-4 py-3 text-xs tabular-nums">{r.pullRequestsCount} ({r.mergedPrCount})</td>
                        <td className="px-4 py-3 text-xs tabular-nums">{r.issuesCount}</td>
                        <td className="px-4 py-3"><Badge value={r.syncStatus} /></td>
                        <td className="px-4 py-3 text-xs text-slate-500">{formatRelativeTime(r.lastSyncedAt)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          {/* Developer Contribution Matrix */}
          <Card>
            <CardHeader
              title="Developer Contribution Matrix"
              subtitle="Multi-factor evaluation: avoids commit-count-only bias"
            />
            {devs.length === 0 ? (
              <EmptyState title="No developer activity recorded yet" />
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left border-collapse">
                  <thead>
                    <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                      <th className="px-4 py-3">Developer</th>
                      <th className="px-4 py-3">PRs (Merged / Rate)</th>
                      <th className="px-4 py-3">Issues Resolved</th>
                      <th className="px-4 py-3">Avg Resolution</th>
                      <th className="px-4 py-3">Tasks (On-Time %)</th>
                      <th className="px-4 py-3">Commits</th>
                      <th className="px-4 py-3">Balanced Score</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100 text-sm">
                    {devs.map((d) => (
                      <tr key={d.userId} className="hover:bg-slate-50">
                        <td className="px-4 py-3">
                          <p className="font-semibold text-slate-900">{d.fullName}</p>
                          <p className="text-xs text-slate-500">
                            @{d.username} {d.githubUsername ? `· GH:@${d.githubUsername}` : ''}
                          </p>
                        </td>
                        <td className="px-4 py-3 text-xs tabular-nums">
                          {d.pullRequestsMerged}/{d.pullRequestsOpened} ({d.prMergeRatePercent}%)
                        </td>
                        <td className="px-4 py-3 text-xs tabular-nums font-medium text-emerald-700">
                          {d.issuesResolved} / {d.issuesAssigned} assigned
                        </td>
                        <td className="px-4 py-3 text-xs tabular-nums text-slate-600">{d.avgResolutionHours}h</td>
                        <td className="px-4 py-3 text-xs tabular-nums">
                          {d.tasksCompleted}/{d.tasksAssigned} ({d.onTimeTaskRatePercent}%)
                        </td>
                        <td className="px-4 py-3 text-xs tabular-nums text-slate-600">{d.commitsCount}</td>
                        <td className="px-4 py-3">
                          <div className="flex items-center gap-2">
                            <div className="w-20 h-2 bg-slate-100 rounded-full overflow-hidden">
                              <div
                                className="h-full bg-indigo-600 rounded-full"
                                style={{ width: `${Math.min(100, d.productivityScore)}%` }}
                              />
                            </div>
                            <span className="text-xs font-semibold text-slate-900 tabular-nums">{d.productivityScore}</span>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          <Card>
            <CardHeader title="Team Activity Stream" subtitle="Recent engineering events across projects" />
            {(analytics.teamActivity || []).length === 0 ? (
              <EmptyState title="No team activity recorded yet" />
            ) : (
              <div className="divide-y divide-slate-100">
                {(analytics.teamActivity || []).map((a) => (
                  <div key={a.id} className="px-5 py-3 flex items-center justify-between gap-4 text-xs">
                    <div>
                      <span className="font-semibold text-slate-800 mr-2">{a.action.replace(/_/g, ' ')}</span>
                      <span className="text-slate-600">{a.description}</span>
                    </div>
                    <span className="text-slate-400 shrink-0">{formatRelativeTime(a.createdAt)}</span>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </>
      ) : null}
    </div>
  );
}
