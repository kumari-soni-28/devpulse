import { useCallback, useEffect, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Pie,
  PieChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { AlertTriangle, CheckCircle2, ClipboardList, Users, UserX } from 'lucide-react';
import { projectApi, teamApi, workloadApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import { formatDate } from '../utils/formatters';

const STATUS_OPTIONS = ['', 'TODO', 'IN_PROGRESS', 'BLOCKED', 'IN_REVIEW', 'DONE'];
const PIE_COLORS = ['#94a3b8', '#4f46e5', '#e11d48', '#8b5cf6', '#10b981'];

export default function TeamWorkloadPage() {
  const [projects, setProjects] = useState([]);
  const [members, setMembers] = useState([]);
  const [projectId, setProjectId] = useState('');
  const [memberId, setMemberId] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [overloadThreshold, setOverloadThreshold] = useState(5);

  const [workload, setWorkload] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadWorkload = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [projRes, teamRes, workRes] = await Promise.all([
        projectApi.list({ page: 0, size: 50 }),
        teamApi.listMembers({
          page: 0,
          size: 100,
          projectId: projectId ? Number(projectId) : undefined,
        }),
        workloadApi.getSummary({
          projectId: projectId ? Number(projectId) : undefined,
          memberId: memberId ? Number(memberId) : undefined,
          status: statusFilter || undefined,
          overloadThreshold: overloadThreshold > 0 ? overloadThreshold : undefined,
        }),
      ]);
      setProjects(projRes?.content || []);
      setMembers(teamRes?.content || []);
      setWorkload(workRes);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load team workload distribution'));
    } finally {
      setLoading(false);
    }
  }, [projectId, memberId, statusFilter, overloadThreshold]);

  useEffect(() => {
    loadWorkload();
  }, [loadWorkload]);

  const developers = workload?.developers || [];
  const unassigned = workload?.unassignedTasks || [];
  const statusBreakdown = (workload?.statusBreakdown || []).filter((item) => item.count > 0);
  const chartData = developers.map((d) => ({
    name: d.fullName || d.username,
    Pending: d.pendingTasks,
    'In Progress': d.inProgressTasks,
    Completed: d.completedTasks,
    Active: d.activeTasks,
  }));

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Team Workload Distribution</h2>
          <p className="text-xs text-slate-500">
            Live task allocation, overload thresholds, completion percentage, and unassigned task queue
          </p>
        </div>
      </div>

      {/* Filters */}
      <Card className="p-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
          <div>
            <label className="block text-[11px] font-medium text-slate-500 mb-1">Project</label>
            <select
              aria-label="Filter workload by project"
              value={projectId}
              onChange={(e) => {
                setProjectId(e.target.value);
                setMemberId('');
              }}
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            >
              <option value="">All Accessible Projects</option>
              {projects.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.projectKey} — {p.name}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[11px] font-medium text-slate-500 mb-1">Team Member</label>
            <select
              aria-label="Filter workload by team member"
              value={memberId}
              onChange={(e) => setMemberId(e.target.value)}
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            >
              <option value="">All Project Developers</option>
              {members.map((m) => (
                <option key={m.userId} value={m.userId}>
                  {m.fullName} (@{m.username})
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[11px] font-medium text-slate-500 mb-1">Task Status</label>
            <select
              aria-label="Filter workload by task status"
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value)}
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            >
              {STATUS_OPTIONS.map((st) => (
                <option key={st || 'ALL'} value={st}>
                  {st ? st.replace(/_/g, ' ') : 'All Task Statuses'}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[11px] font-medium text-slate-500 mb-1">
              Overload Threshold (active tasks)
            </label>
            <input
              aria-label="Overload Threshold"
              type="number"
              min={2}
              max={50}
              value={overloadThreshold}
              onChange={(e) => setOverloadThreshold(Math.max(2, Number(e.target.value) || 5))}
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            />
          </div>
        </div>
      </Card>

      <ErrorBanner message={error} onRetry={loadWorkload} />

      {loading ? (
        <SectionLoader label="Calculating team workload..." />
      ) : workload && (
        <>
          <div className="grid grid-cols-2 lg:grid-cols-5 gap-4">
            <StatCard
              label="Project Developers"
              value={workload.totalDevelopers}
              subtext={`${workload.balancedCount} balanced`}
              icon={Users}
              accent="indigo"
            />
            <StatCard
              label="Assigned Tasks"
              value={workload.totalAssignedTasks}
              subtext={`${workload.overallCompletionPercentage}% completed`}
              icon={ClipboardList}
              accent="sky"
            />
            <StatCard
              label="Overloaded Members"
              value={workload.overloadedCount}
              subtext={`>= ${workload.overloadThreshold} active tasks`}
              icon={AlertTriangle}
              accent="rose"
            />
            <StatCard
              label="Underutilized Members"
              value={workload.underutilizedCount}
              subtext={`<= ${workload.underutilizedThreshold} active task(s)`}
              icon={CheckCircle2}
              accent="amber"
            />
            <StatCard
              label="Unassigned Tasks"
              value={workload.unassignedTasksCount}
              subtext="Needs owner assignment"
              icon={UserX}
              accent="violet"
            />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
            <Card className="lg:col-span-2">
              <CardHeader
                title="Developer Task Distribution"
                subtitle={`Stacked pending, in-progress, and completed counts (overload threshold: ${workload.overloadThreshold} active tasks)`}
              />
              <div className="p-4 h-72">
                {chartData.length === 0 ? (
                  <EmptyState
                    icon={Users}
                    title="No developers in current scope"
                    description="Adjust project or member filters to inspect workload distribution."
                  />
                ) : (
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={chartData}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="name" tick={{ fontSize: 11 }} />
                      <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <ReferenceLine y={workload.overloadThreshold} stroke="#e11d48" strokeDasharray="4 4" />
                      <Bar dataKey="Pending" stackId="a" fill="#f59e0b" />
                      <Bar dataKey="In Progress" stackId="a" fill="#4f46e5" />
                      <Bar dataKey="Completed" stackId="a" fill="#10b981" />
                    </BarChart>
                  </ResponsiveContainer>
                )}
              </div>
            </Card>

            <Card>
              <CardHeader
                title="Task Status Breakdown"
                subtitle="Counts across filtered tasks"
              />
              <div className="p-4 h-72">
                {statusBreakdown.length === 0 ? (
                  <EmptyState
                    icon={ClipboardList}
                    title="No tasks matched"
                    description="No tasks exist for the selected filters."
                  />
                ) : (
                  <ResponsiveContainer width="100%" height="100%">
                    <PieChart>
                      <Pie
                        data={statusBreakdown}
                        dataKey="count"
                        nameKey="status"
                        cx="50%"
                        cy="50%"
                        innerRadius={45}
                        outerRadius={78}
                        label={({ status, count }) => `${status.replace(/_/g, ' ')}: ${count}`}
                      >
                        {statusBreakdown.map((entry, idx) => (
                          <Cell key={entry.status} fill={PIE_COLORS[idx % PIE_COLORS.length]} />
                        ))}
                      </Pie>
                      <Tooltip />
                    </PieChart>
                  </ResponsiveContainer>
                )}
              </div>
            </Card>
          </div>

          {/* Developer Workload Table */}
          <Card>
            <CardHeader
              title="Developer Capacity & Completion"
              subtitle="Overloaded and underutilized developers are highlighted automatically"
            />
            {developers.length === 0 ? (
              <EmptyState
                icon={Users}
                title="No developer workload entries"
                description="Assign developers to a project or create project tasks to track workload."
              />
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase text-[11px]">
                    <tr>
                      <th className="px-4 py-3">Developer</th>
                      <th className="px-4 py-3">Total</th>
                      <th className="px-4 py-3">Pending</th>
                      <th className="px-4 py-3">In Progress</th>
                      <th className="px-4 py-3">Completed</th>
                      <th className="px-4 py-3">Overdue</th>
                      <th className="px-4 py-3">Completion</th>
                      <th className="px-4 py-3">Share</th>
                      <th className="px-4 py-3">Status</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {developers.map((dev) => (
                      <tr
                        key={dev.userId}
                        className={
                          dev.workloadLevel === 'OVERLOADED'
                            ? 'bg-rose-50/40'
                            : dev.workloadLevel === 'UNDERUTILIZED'
                            ? 'bg-amber-50/30'
                            : ''
                        }
                      >
                        <td className="px-4 py-3">
                          <div className="font-semibold text-slate-900">{dev.fullName}</div>
                          <div className="text-[11px] text-slate-500">
                            @{dev.username}
                            {dev.jobTitle ? ` · ${dev.jobTitle}` : ''}
                          </div>
                        </td>
                        <td className="px-4 py-3 font-semibold tabular-nums">{dev.totalTasks}</td>
                        <td className="px-4 py-3 tabular-nums">{dev.pendingTasks}</td>
                        <td className="px-4 py-3 tabular-nums">{dev.inProgressTasks}</td>
                        <td className="px-4 py-3 tabular-nums text-emerald-700 font-medium">{dev.completedTasks}</td>
                        <td className="px-4 py-3 tabular-nums">
                          <span className={dev.overdueTasks > 0 ? 'text-rose-600 font-semibold' : 'text-slate-500'}>
                            {dev.overdueTasks}
                          </span>
                        </td>
                        <td className="px-4 py-3 tabular-nums">{dev.completionPercentage}%</td>
                        <td className="px-4 py-3 tabular-nums">{dev.workloadSharePercent}%</td>
                        <td className="px-4 py-3">
                          <Badge value={dev.workloadLevel} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          {/* Unassigned Tasks */}
          <Card>
            <CardHeader
              title="Unassigned Tasks"
              subtitle={`${unassigned.length} task(s) without an assigned developer`}
            />
            {unassigned.length === 0 ? (
              <EmptyState
                icon={CheckCircle2}
                title="No unassigned tasks"
                description="All tasks matching the current filters have an assigned owner."
              />
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-50 border-b border-slate-200 text-slate-600 uppercase text-[11px]">
                    <tr>
                      <th className="px-4 py-3">Task</th>
                      <th className="px-4 py-3">Project</th>
                      <th className="px-4 py-3">Sprint</th>
                      <th className="px-4 py-3">Priority</th>
                      <th className="px-4 py-3">Status</th>
                      <th className="px-4 py-3">Due Date</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {unassigned.map((task) => (
                      <tr key={task.id}>
                        <td className="px-4 py-3 font-medium text-slate-900">{task.title}</td>
                        <td className="px-4 py-3 font-mono text-slate-600">{task.projectKey}</td>
                        <td className="px-4 py-3 text-slate-600">{task.sprintName || 'Backlog'}</td>
                        <td className="px-4 py-3"><Badge value={task.priority} /></td>
                        <td className="px-4 py-3"><Badge value={task.status} /></td>
                        <td className="px-4 py-3">
                          <span className={task.overdue ? 'text-rose-600 font-semibold' : 'text-slate-600'}>
                            {formatDate(task.dueDate)}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>
        </>
      )}
    </div>
  );
}
