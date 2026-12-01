import { useCallback, useEffect, useState } from 'react';
import { Bug, Calendar, Clock, History, Plus, Search, Trash2 } from 'lucide-react';
import { issueApi, projectApi, repositoryApi, userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatDate, formatDateTime } from '../utils/formatters';

const ISSUE_TYPES = ['BUG', 'CODE_SMELL', 'VULNERABILITY', 'PERFORMANCE', 'TECH_DEBT'];
const ISSUE_STATUSES = ['OPEN', 'IN_PROGRESS', 'IN_REVIEW', 'RESOLVED', 'CLOSED', 'REOPENED'];
const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
const SEVERITIES = ['MINOR', 'MODERATE', 'MAJOR', 'BLOCKER'];

export default function IssuesPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [projects, setProjects] = useState([]);
  const [repositories, setRepositories] = useState([]);
  const [users, setUsers] = useState([]);

  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [priorityFilter, setPriorityFilter] = useState('');
  const [projectFilter, setProjectFilter] = useState('');
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [sortBy, setSortBy] = useState('createdAt,desc');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState({
    projectId: '',
    repositoryId: '',
    assigneeId: '',
    title: '',
    description: '',
    issueType: 'BUG',
    priority: 'MEDIUM',
    severity: 'MODERATE',
    dueDate: '',
  });
  const [saving, setSaving] = useState(false);

  const [resolveModal, setResolveModal] = useState(null);
  const [resolutionNotes, setResolutionNotes] = useState('');

  const [timelineIssue, setTimelineIssue] = useState(null);
  const [historyList, setHistoryList] = useState([]);
  const [loadingHistory, setLoadingHistory] = useState(false);

  const loadIssues = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [issRes, projRes, repoRes, userRes] = await Promise.all([
        issueApi.list({
          page,
          size: 12,
          sort: sortBy,
          search: search || undefined,
          status: statusFilter || undefined,
          priority: priorityFilter || undefined,
          projectId: projectFilter || undefined,
          overdue: overdueOnly ? true : undefined,
        }),
        projectApi.list({ page: 0, size: 50 }),
        repositoryApi.list({ page: 0, size: 50 }),
        userApi.list({ page: 0, size: 100 }),
      ]);
      setData(issRes);
      const projList = projRes.content || [];
      setProjects(projList);
      setRepositories(repoRes.content || []);
      setUsers(userRes.content || []);
      if (projList.length > 0) {
        setForm((f) => (f.projectId ? f : { ...f, projectId: String(projList[0].id) }));
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load issues'));
    } finally {
      setLoading(false);
    }
  }, [page, sortBy, search, statusFilter, priorityFilter, projectFilter, overdueOnly]);

  useEffect(() => {
    loadIssues();
  }, [loadIssues]);

  const openTimeline = async (issue) => {
    setTimelineIssue(issue);
    setLoadingHistory(true);
    try {
      setHistoryList(await issueApi.getHistory(issue.id));
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to load issue timeline'));
    } finally {
      setLoadingHistory(false);
    }
  };

  const handleCreate = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      await issueApi.create({
        projectId: Number(form.projectId),
        repositoryId: form.repositoryId ? Number(form.repositoryId) : null,
        assigneeId: form.assigneeId ? Number(form.assigneeId) : null,
        title: form.title,
        description: form.description,
        issueType: form.issueType,
        priority: form.priority,
        severity: form.severity,
        dueDate: form.dueDate || null,
      });
      toast.success('Issue created');
      setCreateOpen(false);
      setForm((f) => ({ ...f, title: '', description: '', dueDate: '', assigneeId: '', repositoryId: '' }));
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to create issue'));
    } finally {
      setSaving(false);
    }
  };

  const handleAssign = async (issueId, assigneeId) => {
    if (!assigneeId) return;
    try {
      await issueApi.assign(issueId, Number(assigneeId));
      toast.success('Issue assigned');
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handlePriorityChange = async (issueId, priority) => {
    try {
      await issueApi.updatePriority(issueId, priority);
      toast.success('Priority updated');
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleStatusChange = async (issue, newStatus) => {
    if (newStatus === 'RESOLVED' || newStatus === 'CLOSED') {
      setResolveModal({ issue, newStatus });
      setResolutionNotes(issue.resolutionNotes || '');
      return;
    }
    try {
      await issueApi.updateStatus(issue.id, newStatus, null);
      toast.success(`Issue marked ${newStatus.replace(/_/g, ' ')}`);
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const confirmResolution = async (e) => {
    e.preventDefault();
    try {
      await issueApi.updateStatus(resolveModal.issue.id, resolveModal.newStatus, resolutionNotes);
      toast.success('Issue resolution recorded');
      setResolveModal(null);
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleDelete = async (issue) => {
    if (!window.confirm(`Delete issue ${issue.issueKey}?`)) return;
    try {
      await issueApi.remove(issue.id);
      toast.success('Issue deleted');
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const filteredReposForForm = repositories.filter((r) => String(r.projectId) === String(form.projectId));

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Issues & Bugs</h2>
          <p className="text-xs text-slate-500">
            Track aging, overdue deadlines, status transition history, and developer assignment timelines.
          </p>
        </div>
        <button
          type="button"
          onClick={() => setCreateOpen(true)}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
        >
          <Plus className="h-4 w-4" />
          Report Issue
        </button>
      </div>

      <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-3 items-center">
        <div className="relative lg:col-span-2">
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
            placeholder="Search key or title..."
            className="w-full pl-9 pr-3 py-1.5 text-sm border border-slate-200 rounded-lg"
          />
        </div>
        <select
          value={projectFilter}
          onChange={(e) => {
            setPage(0);
            setProjectFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Projects</option>
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.projectKey} — {p.name}
            </option>
          ))}
        </select>
        <select
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Statuses</option>
          {ISSUE_STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, ' ')}
            </option>
          ))}
        </select>
        <select
          value={priorityFilter}
          onChange={(e) => {
            setPage(0);
            setPriorityFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Priorities</option>
          {PRIORITIES.map((p) => (
            <option key={p} value={p}>
              {p}
            </option>
          ))}
        </select>
        <div className="flex items-center justify-between gap-2">
          <select
            value={sortBy}
            onChange={(e) => {
              setPage(0);
              setSortBy(e.target.value);
            }}
            className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-lg bg-white"
          >
            <option value="createdAt,desc">Newest</option>
            <option value="createdAt,asc">Oldest</option>
            <option value="dueDate,asc">Due Date</option>
            <option value="priority,desc">Priority</option>
          </select>
          <label className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-700 cursor-pointer shrink-0">
            <input
              type="checkbox"
              checked={overdueOnly}
              onChange={(e) => {
                setPage(0);
                setOverdueOnly(e.target.checked);
              }}
              className="rounded border-slate-300 text-indigo-600"
            />
            Overdue
          </label>
        </div>
      </Card>

      <ErrorBanner message={error} onRetry={loadIssues} />

      <Card>
        {loading ? (
          <SectionLoader label="Loading issues..." />
        ) : data.content.length === 0 ? (
          <EmptyState icon={Bug} title="No issues found" description="Create an issue or sync a GitHub repository with open issues." />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-4 py-3">Issue & Aging</th>
                    <th className="px-4 py-3">Type / Severity</th>
                    <th className="px-4 py-3">Priority</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Assignee</th>
                    <th className="px-4 py-3">Deadline</th>
                    <th className="px-4 py-3 text-right">Timeline</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {data.content.map((iss) => (
                    <tr key={iss.id} className="hover:bg-slate-50/80">
                      <td className="px-4 py-3">
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-mono text-xs font-semibold text-indigo-600">{iss.issueKey}</span>
                          <span className="font-medium text-slate-900">{iss.title}</span>
                          {iss.overdue && <Badge variant="rose">OVERDUE</Badge>}
                        </div>
                        <p className="text-xs text-slate-500 mt-0.5 inline-flex items-center gap-2 flex-wrap">
                          <span>{iss.projectKey}{iss.repositoryName ? ` · ${iss.repositoryName}` : ''}</span>
                          <span className="inline-flex items-center gap-1 text-slate-500">
                            <Clock className="h-3 w-3" /> Age: {iss.ageDays ?? 0}d
                          </span>
                          {iss.resolutionHours != null && (
                            <span className="text-emerald-700 font-medium">Resolved in {iss.resolutionHours}h</span>
                          )}
                        </p>
                      </td>
                      <td className="px-4 py-3 text-xs">
                        <div className="flex flex-col gap-1 items-start">
                          <span className="text-slate-700 font-medium">{iss.issueType.replace(/_/g, ' ')}</span>
                          <Badge value={iss.severity} />
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        {canManage ? (
                          <select
                            value={iss.priority}
                            onChange={(e) => handlePriorityChange(iss.id, e.target.value)}
                            className="px-2 py-1 text-xs border border-slate-200 rounded-md bg-white"
                          >
                            {PRIORITIES.map((p) => (
                              <option key={p} value={p}>
                                {p}
                              </option>
                            ))}
                          </select>
                        ) : (
                          <Badge value={iss.priority} />
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <select
                          value={iss.status}
                          onChange={(e) => handleStatusChange(iss, e.target.value)}
                          className="px-2 py-1 text-xs border border-slate-200 rounded-md bg-white"
                        >
                          {ISSUE_STATUSES.map((s) => (
                            <option key={s} value={s}>
                              {s.replace(/_/g, ' ')}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="px-4 py-3">
                        <select
                          value={iss.assigneeId || ''}
                          onChange={(e) => handleAssign(iss.id, e.target.value)}
                          className="px-2 py-1 text-xs border border-slate-200 rounded-md bg-white max-w-[140px]"
                        >
                          <option value="">Unassigned</option>
                          {users.map((u) => (
                            <option key={u.id} value={u.id}>
                              {u.fullName}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="px-4 py-3 text-xs text-slate-600 whitespace-nowrap">
                        <span className={`inline-flex items-center gap-1 ${iss.overdue ? 'text-rose-600 font-semibold' : ''}`}>
                          <Calendar className="h-3.5 w-3.5" />
                          {formatDate(iss.dueDate)}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right whitespace-nowrap">
                        <div className="inline-flex items-center gap-1">
                          <button
                            type="button"
                            onClick={() => openTimeline(iss)}
                            className="inline-flex items-center gap-1 px-2 py-1 text-xs font-medium text-indigo-600 hover:bg-indigo-50 rounded"
                            title="View status & assignment timeline"
                          >
                            <History className="h-3.5 w-3.5" />
                            History
                          </button>
                          {canManage && (
                            <button
                              type="button"
                              onClick={() => handleDelete(iss)}
                              className="p-1.5 text-slate-400 hover:text-rose-600 rounded hover:bg-rose-50"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />
          </>
        )}
      </Card>

      {/* Create Modal */}
      <Modal open={createOpen} onClose={() => setCreateOpen(false)} title="Report New Issue">
        <form onSubmit={handleCreate} className="space-y-3.5">
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Project *</label>
              <select
                value={form.projectId}
                onChange={(e) => setForm({ ...form, projectId: e.target.value, repositoryId: '' })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
                required
              >
                <option value="">Select project...</option>
                {projects.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.projectKey} — {p.name}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Repository (optional)</label>
              <select
                value={form.repositoryId}
                onChange={(e) => setForm({ ...form, repositoryId: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              >
                <option value="">None</option>
                {filteredReposForForm.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Title *</label>
            <input
              type="text"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="Concise summary of the bug or defect"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Description</label>
            <textarea
              rows={3}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>

          <div className="grid grid-cols-3 gap-2.5">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Type</label>
              <select
                value={form.issueType}
                onChange={(e) => setForm({ ...form, issueType: e.target.value })}
                className="w-full px-2.5 py-2 text-xs border border-slate-200 rounded-lg bg-white"
              >
                {ISSUE_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {t}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Priority</label>
              <select
                value={form.priority}
                onChange={(e) => setForm({ ...form, priority: e.target.value })}
                className="w-full px-2.5 py-2 text-xs border border-slate-200 rounded-lg bg-white"
              >
                {PRIORITIES.map((p) => (
                  <option key={p} value={p}>
                    {p}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Severity</label>
              <select
                value={form.severity}
                onChange={(e) => setForm({ ...form, severity: e.target.value })}
                className="w-full px-2.5 py-2 text-xs border border-slate-200 rounded-lg bg-white"
              >
                {SEVERITIES.map((s) => (
                  <option key={s} value={s}>
                    {s}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Assignee</label>
              <select
                value={form.assigneeId}
                onChange={(e) => setForm({ ...form, assigneeId: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              >
                <option value="">Unassigned</option>
                {users.map((u) => (
                  <option key={u.id} value={u.id}>
                    {u.fullName}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Target Deadline</label>
              <input
                type="date"
                value={form.dueDate}
                onChange={(e) => setForm({ ...form, dueDate: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setCreateOpen(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {saving ? 'Creating...' : 'Create Issue'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Resolution Modal */}
      <Modal
        open={Boolean(resolveModal)}
        onClose={() => setResolveModal(null)}
        title={`Mark ${resolveModal?.issue?.issueKey} as ${resolveModal?.newStatus}`}
        subtitle="Record resolution notes for audit & analytics tracking."
      >
        <form onSubmit={confirmResolution} className="space-y-4">
          <textarea
            rows={3}
            value={resolutionNotes}
            onChange={(e) => setResolutionNotes(e.target.value)}
            placeholder="Describe the fix, PR link, or root cause..."
            className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
          />
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setResolveModal(null)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button type="submit" className="px-4 py-2 text-xs font-semibold text-white bg-emerald-600 hover:bg-emerald-700 rounded-lg">
              Confirm Resolution
            </button>
          </div>
        </form>
      </Modal>

      {/* Issue Activity Timeline Modal */}
      <Modal
        open={Boolean(timelineIssue)}
        onClose={() => setTimelineIssue(null)}
        title={`Activity Timeline — ${timelineIssue?.issueKey}`}
        subtitle={`${timelineIssue?.title} · Age: ${timelineIssue?.ageDays ?? 0} day(s)`}
        maxWidth="max-w-xl"
      >
        {loadingHistory ? (
          <SectionLoader label="Loading issue history..." />
        ) : historyList.length === 0 ? (
          <EmptyState icon={History} title="No history recorded yet" description="Status transitions and developer assignments will appear here." />
        ) : (
          <div className="space-y-3">
            {historyList.map((item) => (
              <div key={item.id} className="p-3 rounded-xl border border-slate-200/80 bg-slate-50/70 text-xs">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-slate-900">{item.eventType.replace(/_/g, ' ')}</span>
                  <span className="text-slate-400">{formatDateTime(item.createdAt)}</span>
                </div>
                <p className="text-slate-700 mt-1">
                  <span className="font-medium">{item.fieldName}</span>:{' '}
                  {item.fromValue ? <span className="line-through text-slate-400 mr-1.5">{item.fromValue}</span> : null}
                  <span className="font-semibold text-indigo-700">{item.toValue}</span>
                </p>
                {item.notes && <p className="text-slate-600 mt-1 italic">"{item.notes}"</p>}
                {item.changedByUsername && <p className="text-[11px] text-slate-400 mt-1">by @{item.changedByUsername}</p>}
              </div>
            ))}
          </div>
        )}
      </Modal>
    </div>
  );
}
