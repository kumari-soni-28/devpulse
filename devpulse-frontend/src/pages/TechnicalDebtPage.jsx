import { useCallback, useEffect, useState } from 'react';
import { Clock, Code2, Plus, Search, Wrench } from 'lucide-react';
import {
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
import { projectApi, qualityApi, repositoryApi, teamApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { SectionLoader } from '../components/common/Spinner';

const DEBT_STATUSES = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'DEFERRED', 'WONT_FIX'];
const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFORMATIONAL'];
const DEBT_CATEGORIES = ['MAINTAINABILITY', 'CODE_SMELL', 'COMPLEXITY', 'DUPLICATION', 'DEPENDENCY', 'SECURITY', 'RELIABILITY'];

function formatMinutes(mins) {
  if (mins == null) return 'Not Estimated';
  if (mins === 0) return '0m';
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return h > 0 ? `${h}h ${m}m` : `${m}m`;
}

export default function TechnicalDebtPage() {
  const toast = useToast();

  const [projects, setProjects] = useState([]);
  const [repositories, setRepositories] = useState([]);
  const [teamMembers, setTeamMembers] = useState([]);

  const [projectId, setProjectId] = useState('');
  const [repositoryId, setRepositoryId] = useState('');
  const [language, setLanguage] = useState('');
  const [severity, setSeverity] = useState('');
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState('');
  const [period, setPeriod] = useState('WEEKLY');
  const [page, setPage] = useState(0);

  const [summary, setSummary] = useState(null);
  const [records, setRecords] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [createForm, setCreateForm] = useState({
    projectId: '',
    repositoryId: '',
    assigneeId: '',
    title: '',
    description: '',
    programmingLanguage: '',
    severity: 'MEDIUM',
    category: 'MAINTAINABILITY',
    estimatedMinutes: '',
    estimated: true,
    notes: '',
  });
  const [updateTarget, setUpdateTarget] = useState(null);
  const [updateForm, setUpdateForm] = useState({
    remediationStatus: 'IN_PROGRESS',
    remainingMinutes: '',
    notes: '',
  });
  const [assignTarget, setAssignTarget] = useState(null);
  const [assigneeId, setAssigneeId] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    Promise.all([
      projectApi.list({ size: 50 }).catch(() => ({ content: [] })),
      repositoryApi.list({ size: 100 }).catch(() => ({ content: [] })),
      teamApi.listMembers({ size: 100 }).catch(() => ({ content: [] })),
    ]).then(([projRes, repoRes, teamRes]) => {
      const list = projRes.content || [];
      setProjects(list);
      setRepositories(repoRes.content || []);
      setTeamMembers((teamRes.content || []).filter((m) => m.active));
      if (list.length > 0) {
        setCreateForm((prev) => ({ ...prev, projectId: String(list[0].id) }));
      }
    });
  }, []);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const summaryParams = { period };
      if (projectId) summaryParams.projectId = projectId;
      if (repositoryId) summaryParams.repositoryId = repositoryId;
      if (language) summaryParams.language = language;
      if (severity) summaryParams.severity = severity;

      const recordParams = { page, size: 12 };
      if (projectId) recordParams.projectId = projectId;
      if (repositoryId) recordParams.repositoryId = repositoryId;
      if (language) recordParams.language = language;
      if (severity) recordParams.severity = severity;
      if (status) recordParams.status = status;
      if (search.trim()) recordParams.search = search.trim();

      const [sumRes, recRes] = await Promise.all([
        qualityApi.getDebtSummary(summaryParams),
        qualityApi.getDebtRecords(recordParams),
      ]);
      setSummary(sumRes);
      setRecords(recRes);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load technical debt analytics'));
    } finally {
      setLoading(false);
    }
  }, [period, projectId, repositoryId, language, severity, status, search, page]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleCreate = async (e) => {
    e.preventDefault();
    if (!createForm.projectId || !createForm.title.trim()) {
      toast.error('Project and title are required');
      return;
    }
    setSaving(true);
    try {
      await qualityApi.createDebtRecord({
        projectId: Number(createForm.projectId),
        repositoryId: createForm.repositoryId ? Number(createForm.repositoryId) : null,
        assigneeId: createForm.assigneeId ? Number(createForm.assigneeId) : null,
        title: createForm.title.trim(),
        description: createForm.description.trim() || null,
        programmingLanguage: createForm.programmingLanguage.trim() || null,
        severity: createForm.severity,
        category: createForm.category,
        estimatedMinutes: createForm.estimatedMinutes !== '' ? Number(createForm.estimatedMinutes) : null,
        estimated: createForm.estimatedMinutes !== '' && createForm.estimated,
        notes: createForm.notes.trim() || null,
      });
      toast.success('Technical debt remediation task created');
      setCreateOpen(false);
      setCreateForm((prev) => ({ ...prev, title: '', description: '', estimatedMinutes: '', notes: '' }));
      loadData();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to create technical debt record'));
    } finally {
      setSaving(false);
    }
  };

  const handleUpdate = async (e) => {
    e.preventDefault();
    if (!updateTarget) return;
    setSaving(true);
    try {
      await qualityApi.updateDebtRecord(updateTarget.id, {
        remediationStatus: updateForm.remediationStatus,
        remainingMinutes: updateForm.remainingMinutes !== '' ? Number(updateForm.remainingMinutes) : null,
        notes: updateForm.notes.trim() || null,
      });
      toast.success('Updated technical debt remediation status');
      setUpdateTarget(null);
      loadData();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update remediation status'));
    } finally {
      setSaving(false);
    }
  };

  const handleAssign = async (e) => {
    e.preventDefault();
    if (!assignTarget) return;
    setSaving(true);
    try {
      await qualityApi.assignDebtRecord(assignTarget.id, assigneeId ? Number(assigneeId) : null);
      toast.success('Updated technical debt assignee');
      setAssignTarget(null);
      loadData();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to assign technical debt item'));
    } finally {
      setSaving(false);
    }
  };

  const filteredRepos = projectId
    ? repositories.filter((r) => String(r.projectId) === String(projectId))
    : repositories;

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Technical Debt Tracker</h2>
          <p className="text-xs text-slate-500">
            Track remediation effort, maintainability problems, debt trends, and reductions across repositories.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="inline-flex rounded-lg border border-slate-200 bg-white p-0.5">
            {['WEEKLY', 'MONTHLY'].map((p) => (
              <button
                key={p}
                type="button"
                onClick={() => setPeriod(p)}
                className={`px-3 py-1 text-xs font-medium rounded-md transition-colors ${
                  period === p ? 'bg-indigo-600 text-white' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {p === 'WEEKLY' ? 'Weekly' : 'Monthly'}
              </button>
            ))}
          </div>
          {projects.length > 0 && (
            <button
              type="button"
              onClick={() => setCreateOpen(true)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 text-white text-xs font-medium hover:bg-indigo-700"
            >
              <Plus className="h-3.5 w-3.5" />
              Log Debt Task
            </button>
          )}
        </div>
      </div>

      <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-2.5">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            placeholder="Search debt items..."
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
            className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>
        <select
          aria-label="Filter by project"
          value={projectId}
          onChange={(e) => {
            setPage(0);
            setProjectId(e.target.value);
            setRepositoryId('');
          }}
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
          value={repositoryId}
          onChange={(e) => {
            setPage(0);
            setRepositoryId(e.target.value);
          }}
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
          aria-label="Filter by severity"
          value={severity}
          onChange={(e) => {
            setPage(0);
            setSeverity(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Severities</option>
          {SEVERITIES.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>
        <select
          aria-label="Filter by remediation status"
          value={status}
          onChange={(e) => {
            setPage(0);
            setStatus(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Statuses</option>
          {DEBT_STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, ' ')}
            </option>
          ))}
        </select>
      </Card>

      <ErrorBanner message={error} onRetry={loadData} />

      {loading ? (
        <SectionLoader label="Loading technical debt..." />
      ) : (
        <>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3.5">
            <StatCard
              label="Outstanding Debt"
              value={summary?.hasData ? formatMinutes(summary.outstandingDebtMinutes) : 'Unavailable'}
              subtext={
                summary?.hasData
                  ? `${summary.exactRecordsCount} exact · ${summary.estimatedRecordsCount} estimated`
                  : 'No debt tracked'
              }
              icon={Clock}
              accent="rose"
            />
            <StatCard
              label="Resolved Debt"
              value={summary?.hasData ? formatMinutes(summary.resolvedDebtMinutes) : 'Unavailable'}
              subtext={summary?.hasData ? `Total tracked: ${formatMinutes(summary.totalDebtMinutes)}` : 'No remediation history'}
              icon={Wrench}
              accent="emerald"
            />
            <StatCard
              label="Unresolved Code Smells"
              value={summary?.hasData ? summary.unresolvedCodeSmellsCount : 'N/A'}
              subtext={`${summary?.maintainabilityIssuesCount ?? 0} maintainability items`}
              icon={Code2}
              accent="amber"
            />
            <StatCard
              label="Tracked Remediation Items"
              value={summary?.totalRecordsCount ?? 0}
              subtext="Linked issues & debt tasks"
              icon={Wrench}
              accent="indigo"
            />
          </div>

          {summary?.hasData && (summary.debtTrends?.length > 0 || summary.debtByRepository?.length > 0) && (
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              <Card>
                <CardHeader title="Technical Debt Trend" subtitle="Outstanding vs resolved minutes over recorded periods" />
                <div className="p-4 h-64">
                  {summary.debtTrends?.length ? (
                    <ResponsiveContainer width="100%" height="100%">
                      <LineChart data={summary.debtTrends}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                        <XAxis dataKey="period" tick={{ fontSize: 11 }} />
                        <YAxis tick={{ fontSize: 11 }} />
                        <Tooltip />
                        <Legend wrapperStyle={{ fontSize: 11 }} />
                        <Line type="monotone" dataKey="outstandingMinutes" name="Outstanding (min)" stroke="#e11d48" strokeWidth={2} />
                        <Line type="monotone" dataKey="resolvedMinutes" name="Resolved (min)" stroke="#10b981" strokeWidth={2} />
                      </LineChart>
                    </ResponsiveContainer>
                  ) : (
                    <EmptyState icon={Clock} title="No Trend Points" description="Import or sync multiple periods to inspect debt trends." />
                  )}
                </div>
              </Card>

              <Card>
                <CardHeader title="Debt by Repository & Language" subtitle="Minutes of outstanding remediation effort" />
                <div className="p-4 h-64">
                  {summary.debtByRepository?.length ? (
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={summary.debtByRepository}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                        <XAxis dataKey="repositoryName" tick={{ fontSize: 10 }} />
                        <YAxis tick={{ fontSize: 11 }} />
                        <Tooltip />
                        <Legend wrapperStyle={{ fontSize: 11 }} />
                        <Bar dataKey="outstandingMinutes" name="Outstanding (min)" fill="#e11d48" radius={[4, 4, 0, 0]} />
                        <Bar dataKey="resolvedMinutes" name="Resolved (min)" fill="#10b981" radius={[4, 4, 0, 0]} />
                      </BarChart>
                    </ResponsiveContainer>
                  ) : (
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={summary.debtByLanguage || []}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                        <XAxis dataKey="language" tick={{ fontSize: 11 }} />
                        <YAxis tick={{ fontSize: 11 }} />
                        <Tooltip />
                        <Bar dataKey="outstandingMinutes" name="Outstanding (min)" fill="#6366f1" radius={[4, 4, 0, 0]} />
                      </BarChart>
                    </ResponsiveContainer>
                  )}
                </div>
              </Card>
            </div>
          )}

          <Card>
            <CardHeader title="Outstanding & Tracked Technical Debt" subtitle="Assign remediation work and log progress notes" />
            {records.content?.length === 0 ? (
              <EmptyState
                icon={Clock}
                title="No Technical Debt Records"
                description="Technical debt records appear automatically when SonarQube reports effort or when created manually."
              />
            ) : (
              <>
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-slate-50 text-slate-500 border-b border-slate-100">
                      <tr>
                        <th className="px-4 py-2.5 font-medium">Remediation Item</th>
                        <th className="px-4 py-2.5 font-medium">Severity</th>
                        <th className="px-4 py-2.5 font-medium">Source / Language</th>
                        <th className="px-4 py-2.5 font-medium">Effort (Remaining / Total)</th>
                        <th className="px-4 py-2.5 font-medium">Status</th>
                        <th className="px-4 py-2.5 font-medium">Assignee</th>
                        <th className="px-4 py-2.5 font-medium text-right">Actions</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {records.content.map((rec) => (
                        <tr key={rec.id} className="hover:bg-slate-50/60">
                          <td className="px-4 py-3 max-w-sm">
                            <p className="font-medium text-slate-900">{rec.title}</p>
                            <p className="text-[11px] text-slate-500 truncate">
                              {rec.projectName}
                              {rec.repositoryName ? ` · ${rec.repositoryName}` : ''}
                              {rec.notes ? ` · "${rec.notes}"` : ''}
                            </p>
                          </td>
                          <td className="px-4 py-3">
                            <Badge value={rec.severity} />
                          </td>
                          <td className="px-4 py-3">
                            <div className="flex items-center gap-1">
                              <Badge>{rec.sourceTool}</Badge>
                              {rec.programmingLanguage && <span className="text-slate-600">{rec.programmingLanguage}</span>}
                            </div>
                          </td>
                          <td className="px-4 py-3 tabular-nums">
                            {rec.estimatedMinutes != null ? (
                              <span>
                                {formatMinutes(rec.remainingMinutes)} / {formatMinutes(rec.estimatedMinutes)}
                                {rec.estimated && (
                                  <span className="ml-1 text-[10px] px-1.5 py-0.5 rounded bg-amber-50 text-amber-700 border border-amber-200">
                                    Estimated
                                  </span>
                                )}
                              </span>
                            ) : (
                              <span className="text-slate-400">Not Estimated</span>
                            )}
                          </td>
                          <td className="px-4 py-3">
                            <Badge value={rec.remediationStatus} />
                          </td>
                          <td className="px-4 py-3 text-slate-700">{rec.assigneeName || 'Unassigned'}</td>
                          <td className="px-4 py-3 text-right">
                            <div className="inline-flex gap-1.5">
                              <button
                                type="button"
                                onClick={() => {
                                  setAssignTarget(rec);
                                  setAssigneeId(rec.assigneeId ? String(rec.assigneeId) : '');
                                }}
                                className="px-2 py-1 rounded border border-slate-200 text-[11px] text-slate-700 hover:bg-slate-50"
                              >
                                Assign
                              </button>
                              <button
                                type="button"
                                onClick={() => {
                                  setUpdateTarget(rec);
                                  setUpdateForm({
                                    remediationStatus: rec.remediationStatus,
                                    remainingMinutes: rec.remainingMinutes != null ? String(rec.remainingMinutes) : '',
                                    notes: rec.notes || '',
                                  });
                                }}
                                className="px-2 py-1 rounded border border-indigo-200 text-[11px] text-indigo-700 hover:bg-indigo-50"
                              >
                                Update
                              </button>
                            </div>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <div className="px-4 py-3 border-t border-slate-100">
                  <Pagination
                    page={records.page}
                    totalPages={records.totalPages}
                    totalElements={records.totalElements}
                    onPageChange={setPage}
                  />
                </div>
              </>
            )}
          </Card>
        </>
      )}

      <Modal open={createOpen} onClose={() => setCreateOpen(false)} title="Log Technical Debt Task">
        <form onSubmit={handleCreate} className="space-y-3 text-xs">
          <div className="grid grid-cols-2 gap-2.5">
            <div>
              <label className="block font-medium text-slate-700 mb-1">Project</label>
              <select
                value={createForm.projectId}
                onChange={(e) => setCreateForm((p) => ({ ...p, projectId: e.target.value, repositoryId: '' }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                {projects.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.name}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Repository (Optional)</label>
              <select
                value={createForm.repositoryId}
                onChange={(e) => setCreateForm((p) => ({ ...p, repositoryId: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                <option value="">None</option>
                {repositories
                  .filter((r) => String(r.projectId) === String(createForm.projectId))
                  .map((r) => (
                    <option key={r.id} value={r.id}>
                      {r.fullName}
                    </option>
                  ))}
              </select>
            </div>
          </div>

          <div>
            <label className="block font-medium text-slate-700 mb-1">Title</label>
            <input
              type="text"
              required
              value={createForm.title}
              onChange={(e) => setCreateForm((p) => ({ ...p, title: e.target.value }))}
              placeholder="Refactor high-complexity payment parser"
              className="w-full px-3 py-2 rounded-lg border border-slate-200"
            />
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div>
              <label className="block font-medium text-slate-700 mb-1">Severity</label>
              <select
                value={createForm.severity}
                onChange={(e) => setCreateForm((p) => ({ ...p, severity: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                {SEVERITIES.map((s) => (
                  <option key={s} value={s}>
                    {s}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Category</label>
              <select
                value={createForm.category}
                onChange={(e) => setCreateForm((p) => ({ ...p, category: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                {DEBT_CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Estimated Effort (min)</label>
              <input
                type="number"
                min="0"
                value={createForm.estimatedMinutes}
                onChange={(e) => setCreateForm((p) => ({ ...p, estimatedMinutes: e.target.value }))}
                placeholder="Optional"
                className="w-full px-3 py-2 rounded-lg border border-slate-200"
              />
            </div>
          </div>

          <div className="grid grid-cols-2 gap-2.5">
            <div>
              <label className="block font-medium text-slate-700 mb-1">Language</label>
              <input
                type="text"
                value={createForm.programmingLanguage}
                onChange={(e) => setCreateForm((p) => ({ ...p, programmingLanguage: e.target.value }))}
                placeholder="Java / JavaScript"
                className="w-full px-3 py-2 rounded-lg border border-slate-200"
              />
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Assignee</label>
              <select
                value={createForm.assigneeId}
                onChange={(e) => setCreateForm((p) => ({ ...p, assigneeId: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                <option value="">Unassigned</option>
                {teamMembers.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <label className="block font-medium text-slate-700 mb-1">Notes</label>
            <textarea
              rows={2}
              value={createForm.notes}
              onChange={(e) => setCreateForm((p) => ({ ...p, notes: e.target.value }))}
              className="w-full px-3 py-2 rounded-lg border border-slate-200"
            />
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setCreateOpen(false)} className="px-3 py-1.5 rounded-lg border border-slate-200">
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700 disabled:opacity-60"
            >
              Create Debt Task
            </button>
          </div>
        </form>
      </Modal>

      <Modal open={Boolean(updateTarget)} onClose={() => setUpdateTarget(null)} title="Update Remediation Status">
        {updateTarget && (
          <form onSubmit={handleUpdate} className="space-y-3 text-xs">
            <div>
              <label className="block font-medium text-slate-700 mb-1">Remediation Status</label>
              <select
                aria-label="Remediation Status"
                value={updateForm.remediationStatus}
                onChange={(e) => setUpdateForm((p) => ({ ...p, remediationStatus: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
              >
                {DEBT_STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {s.replace(/_/g, ' ')}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Remaining Minutes</label>
              <input
                type="number"
                min="0"
                value={updateForm.remainingMinutes}
                onChange={(e) => setUpdateForm((p) => ({ ...p, remainingMinutes: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200"
              />
            </div>
            <div>
              <label className="block font-medium text-slate-700 mb-1">Notes</label>
              <textarea
                rows={3}
                value={updateForm.notes}
                onChange={(e) => setUpdateForm((p) => ({ ...p, notes: e.target.value }))}
                className="w-full px-3 py-2 rounded-lg border border-slate-200"
              />
            </div>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setUpdateTarget(null)} className="px-3 py-1.5 rounded-lg border border-slate-200">
                Cancel
              </button>
              <button
                type="submit"
                disabled={saving}
                className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700 disabled:opacity-60"
              >
                Save Update
              </button>
            </div>
          </form>
        )}
      </Modal>

      <Modal open={Boolean(assignTarget)} onClose={() => setAssignTarget(null)} title="Assign Debt Remediation">
        {assignTarget && (
          <form onSubmit={handleAssign} className="space-y-3 text-xs">
            <p className="text-slate-600">
              Assign <span className="font-semibold text-slate-900">{assignTarget.title}</span>
            </p>
            <select
              value={assigneeId}
              onChange={(e) => setAssigneeId(e.target.value)}
              className="w-full px-3 py-2 rounded-lg border border-slate-200 bg-white"
            >
              <option value="">Unassigned</option>
              {teamMembers.map((m) => (
                <option key={m.userId} value={m.userId}>
                  {m.fullName} (@{m.username})
                </option>
              ))}
            </select>
            <div className="flex justify-end gap-2">
              <button type="button" onClick={() => setAssignTarget(null)} className="px-3 py-1.5 rounded-lg border border-slate-200">
                Cancel
              </button>
              <button
                type="submit"
                disabled={saving}
                className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white font-medium hover:bg-indigo-700 disabled:opacity-60"
              >
                Save Assignee
              </button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
