import { useCallback, useEffect, useState } from 'react';
import { Calendar, CheckSquare, Plus, Search, Trash2 } from 'lucide-react';
import { projectApi, taskApi, userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatDate } from '../utils/formatters';

const TASK_STATUSES = ['TODO', 'IN_PROGRESS', 'BLOCKED', 'IN_REVIEW', 'DONE'];
const PRIORITIES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

export default function TasksPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [projects, setProjects] = useState([]);
  const [users, setUsers] = useState([]);

  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [overdueOnly, setOverdueOnly] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState({
    projectId: '',
    assigneeId: '',
    title: '',
    description: '',
    priority: 'MEDIUM',
    estimatedHours: 4,
    dueDate: '',
  });
  const [saving, setSaving] = useState(false);

  const loadTasks = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [taskRes, projRes, userRes] = await Promise.all([
        taskApi.list({
          page,
          size: 12,
          search: search || undefined,
          status: statusFilter || undefined,
          overdue: overdueOnly ? true : undefined,
        }),
        projectApi.list({ page: 0, size: 50 }),
        userApi.list({ page: 0, size: 100 }),
      ]);
      setData(taskRes);
      const projList = projRes.content || [];
      setProjects(projList);
      setUsers(userRes.content || []);
      if (projList.length > 0) {
        setForm((f) => (f.projectId ? f : { ...f, projectId: String(projList[0].id) }));
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load tasks'));
    } finally {
      setLoading(false);
    }
  }, [page, search, statusFilter, overdueOnly]);

  useEffect(() => {
    loadTasks();
  }, [loadTasks]);

  const handleCreate = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      await taskApi.create({
        projectId: Number(form.projectId),
        assigneeId: form.assigneeId ? Number(form.assigneeId) : null,
        title: form.title,
        description: form.description,
        priority: form.priority,
        estimatedHours: form.estimatedHours ? Number(form.estimatedHours) : null,
        dueDate: form.dueDate || null,
      });
      toast.success('Task created');
      setCreateOpen(false);
      setForm((f) => ({ ...f, title: '', description: '', dueDate: '', assigneeId: '' }));
      loadTasks();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to create task'));
    } finally {
      setSaving(false);
    }
  };

  const handleStatusChange = async (taskId, status) => {
    try {
      await taskApi.updateStatus(taskId, status, null);
      toast.success('Task status updated');
      loadTasks();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleAssign = async (taskId, assigneeId) => {
    if (!assigneeId) return;
    try {
      await taskApi.assign(taskId, Number(assigneeId));
      toast.success('Task assigned');
      loadTasks();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleDeadlineChange = async (taskId, dueDate) => {
    if (!dueDate) return;
    try {
      await taskApi.updateDeadline(taskId, dueDate);
      toast.success('Deadline updated');
      loadTasks();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleDelete = async (task) => {
    if (!window.confirm(`Delete task "${task.title}"?`)) return;
    try {
      await taskApi.remove(task.id);
      toast.success('Task deleted');
      loadTasks();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Tasks & Deadlines</h2>
          <p className="text-xs text-slate-500">Assign engineering tasks, update sprint status, and monitor overdue milestones.</p>
        </div>
        <button
          type="button"
          onClick={() => setCreateOpen(true)}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
        >
          <Plus className="h-4 w-4" />
          New Task
        </button>
      </div>

      <Card className="p-3.5 flex flex-col sm:flex-row items-stretch sm:items-center gap-3">
        <div className="relative flex-1">
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
            placeholder="Search tasks..."
            className="w-full pl-9 pr-3 py-1.5 text-sm border border-slate-200 rounded-lg"
          />
        </div>
        <select
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Statuses</option>
          {TASK_STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, ' ')}
            </option>
          ))}
        </select>
        <label className="inline-flex items-center gap-2 text-xs font-semibold text-slate-700 px-2 cursor-pointer">
          <input
            type="checkbox"
            checked={overdueOnly}
            onChange={(e) => {
              setPage(0);
              setOverdueOnly(e.target.checked);
            }}
            className="rounded border-slate-300 text-indigo-600"
          />
          Overdue only
        </label>
      </Card>

      <ErrorBanner message={error} onRetry={loadTasks} />

      <Card>
        {loading ? (
          <SectionLoader label="Loading tasks..." />
        ) : data.content.length === 0 ? (
          <EmptyState icon={CheckSquare} title="No tasks found" description="Create a sprint task to start tracking deadlines." />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-4 py-3">Task</th>
                    <th className="px-4 py-3">Priority</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Assignee</th>
                    <th className="px-4 py-3">Due Date</th>
                    {canManage && <th className="px-4 py-3 text-right">Delete</th>}
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {data.content.map((t) => (
                    <tr key={t.id} className="hover:bg-slate-50/80">
                      <td className="px-4 py-3">
                        <div className="flex items-center gap-2">
                          <span className="font-medium text-slate-900">{t.title}</span>
                          {t.overdue && <Badge variant="rose">OVERDUE</Badge>}
                        </div>
                        <p className="text-xs text-slate-500 mt-0.5">
                          <span className="font-mono text-indigo-600">{t.projectKey}</span>
                          {t.estimatedHours != null ? ` · Est: ${t.estimatedHours}h` : ''}
                        </p>
                      </td>
                      <td className="px-4 py-3">
                        <Badge value={t.priority} />
                      </td>
                      <td className="px-4 py-3">
                        <select
                          value={t.status}
                          onChange={(e) => handleStatusChange(t.id, e.target.value)}
                          className="px-2 py-1 text-xs border border-slate-200 rounded-md bg-white"
                        >
                          {TASK_STATUSES.map((s) => (
                            <option key={s} value={s}>
                              {s.replace(/_/g, ' ')}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td className="px-4 py-3">
                        <select
                          value={t.assigneeId || ''}
                          onChange={(e) => handleAssign(t.id, e.target.value)}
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
                      <td className="px-4 py-3 text-xs">
                        {canManage ? (
                          <input
                            type="date"
                            value={t.dueDate || ''}
                            onChange={(e) => handleDeadlineChange(t.id, e.target.value)}
                            className="px-2 py-1 text-xs border border-slate-200 rounded-md"
                          />
                        ) : (
                          <span className="inline-flex items-center gap-1 text-slate-600">
                            <Calendar className="h-3.5 w-3.5 text-slate-400" />
                            {formatDate(t.dueDate)}
                          </span>
                        )}
                      </td>
                      {canManage && (
                        <td className="px-4 py-3 text-right">
                          <button
                            type="button"
                            onClick={() => handleDelete(t)}
                            className="p-1.5 text-slate-400 hover:text-rose-600 rounded hover:bg-rose-50"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </td>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />
          </>
        )}
      </Card>

      <Modal open={createOpen} onClose={() => setCreateOpen(false)} title="Create Task">
        <form onSubmit={handleCreate} className="space-y-3.5">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Project *</label>
            <select
              value={form.projectId}
              onChange={(e) => setForm({ ...form, projectId: e.target.value })}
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
            <label className="block text-xs font-semibold text-slate-700 mb-1">Task Title *</label>
            <input
              type="text"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="Implement webhook signature validation"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Description</label>
            <textarea
              rows={2}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>
          <div className="grid grid-cols-3 gap-2.5">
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
              <label className="block text-xs font-semibold text-slate-700 mb-1">Est. Hours</label>
              <input
                type="number"
                min={0}
                value={form.estimatedHours}
                onChange={(e) => setForm({ ...form, estimatedHours: e.target.value })}
                className="w-full px-2.5 py-2 text-xs border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Due Date</label>
              <input
                type="date"
                value={form.dueDate}
                onChange={(e) => setForm({ ...form, dueDate: e.target.value })}
                className="w-full px-2.5 py-2 text-xs border border-slate-200 rounded-lg"
              />
            </div>
          </div>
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
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setCreateOpen(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {saving ? 'Saving...' : 'Create Task'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
