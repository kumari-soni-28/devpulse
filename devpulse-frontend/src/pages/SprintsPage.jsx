import { useCallback, useEffect, useState } from 'react';
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { ArrowRight, Calendar, CheckCircle2, Flag, Pencil, Play, Plus, Trash2 } from 'lucide-react';
import { projectApi, sprintApi, taskApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import { formatDate } from '../utils/formatters';

const TASK_STATUSES = ['TODO', 'IN_PROGRESS', 'IN_REVIEW', 'BLOCKED', 'DONE'];

const INITIAL_SPRINT_FORM = (projectId = '') => ({
  projectId,
  name: '',
  goal: '',
  startDate: new Date().toISOString().slice(0, 10),
  endDate: new Date(Date.now() + 14 * 86400000).toISOString().slice(0, 10),
  status: 'PLANNED',
});

export default function SprintsPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [projects, setProjects] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [sprints, setSprints] = useState([]);
  const [selectedSprintId, setSelectedSprintId] = useState(null);
  const [board, setBoard] = useState(null);

  const [loading, setLoading] = useState(true);
  const [boardLoading, setBoardLoading] = useState(false);
  const [error, setError] = useState('');

  const [modalOpen, setModalOpen] = useState(false);
  const [editingSprint, setEditingSprint] = useState(null);
  const [form, setForm] = useState(INITIAL_SPRINT_FORM(''));
  const [formError, setFormError] = useState('');
  const [saving, setSaving] = useState(false);

  const loadBoard = useCallback(async (sprintId) => {
    if (!sprintId) {
      setBoard(null);
      return;
    }
    setBoardLoading(true);
    try {
      const res = await sprintApi.getBoard(sprintId);
      setBoard(res);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load sprint board'));
    } finally {
      setBoardLoading(false);
    }
  }, []);

  const loadSprints = useCallback(async (projectOverride) => {
    setLoading(true);
    setError('');
    try {
      const projRes = await projectApi.list({ page: 0, size: 50 });
      const projList = projRes?.content || [];
      setProjects(projList);

      const effectiveProjId = projectOverride !== undefined ? projectOverride : selectedProjectId;
      const sprintList = await sprintApi.list({
        projectId: effectiveProjId ? Number(effectiveProjId) : undefined,
      });
      setSprints(sprintList || []);

      if (sprintList && sprintList.length > 0) {
        const stillExists = sprintList.some((s) => s.id === selectedSprintId);
        const preferred = stillExists
          ? selectedSprintId
          : (sprintList.find((s) => s.status === 'ACTIVE')?.id || sprintList[0].id);
        setSelectedSprintId(preferred);
        await loadBoard(preferred);
      } else {
        setSelectedSprintId(null);
        setBoard(null);
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load sprints'));
    } finally {
      setLoading(false);
    }
  }, [selectedProjectId, selectedSprintId, loadBoard]);

  useEffect(() => {
    loadSprints();
  }, [loadSprints]);

  const openCreateModal = () => {
    const defaultProj = selectedProjectId || (projects[0]?.id ? String(projects[0].id) : '');
    setEditingSprint(null);
    setForm(INITIAL_SPRINT_FORM(defaultProj));
    setFormError('');
    setModalOpen(true);
  };

  const openEditModal = (sprint) => {
    setEditingSprint(sprint);
    setForm({
      projectId: String(sprint.projectId),
      name: sprint.name,
      goal: sprint.goal || '',
      startDate: sprint.startDate,
      endDate: sprint.endDate,
      status: sprint.status,
    });
    setFormError('');
    setModalOpen(true);
  };

  const handleSaveSprint = async (e) => {
    e.preventDefault();
    setFormError('');
    if (!form.name.trim()) {
      setFormError('Sprint name is required');
      return;
    }
    if (!form.startDate || !form.endDate) {
      setFormError('Start date and end date are required');
      return;
    }
    if (form.endDate < form.startDate) {
      setFormError('End date cannot be before start date');
      return;
    }

    setSaving(true);
    try {
      if (editingSprint) {
        await sprintApi.update(editingSprint.id, {
          name: form.name.trim(),
          goal: form.goal.trim() || null,
          startDate: form.startDate,
          endDate: form.endDate,
          status: form.status,
        });
        toast.success('Sprint updated');
      } else {
        if (!form.projectId) {
          setFormError('Project is required');
          setSaving(false);
          return;
        }
        const created = await sprintApi.create({
          projectId: Number(form.projectId),
          name: form.name.trim(),
          goal: form.goal.trim() || null,
          startDate: form.startDate,
          endDate: form.endDate,
          status: form.status,
        });
        setSelectedSprintId(created.id);
        toast.success('Sprint created');
      }
      setModalOpen(false);
      await loadSprints();
    } catch (err) {
      setFormError(getErrorMessage(err, 'Failed to save sprint'));
    } finally {
      setSaving(false);
    }
  };

  const handleTransitionStatus = async (sprint, status) => {
    try {
      await sprintApi.updateStatus(sprint.id, status);
      toast.success(`Sprint marked ${status}`);
      window.dispatchEvent(new Event('devpulse:notifications-changed'));
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update sprint status'));
    }
  };

  const handleDeleteSprint = async (sprint) => {
    if (!window.confirm(`Delete sprint "${sprint.name}"? Tasks will return to the project backlog.`)) {
      return;
    }
    try {
      await sprintApi.remove(sprint.id);
      toast.success('Sprint deleted');
      if (selectedSprintId === sprint.id) {
        setSelectedSprintId(null);
      }
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to delete sprint'));
    }
  };

  const handleAssignTaskToSprint = async (taskId) => {
    if (!selectedSprintId) return;
    try {
      await sprintApi.assignItems(selectedSprintId, { taskIds: [taskId] });
      toast.success('Task added to sprint');
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to assign task to sprint'));
    }
  };

  const handleAssignIssueToSprint = async (issueId) => {
    if (!selectedSprintId) return;
    try {
      await sprintApi.assignItems(selectedSprintId, { issueIds: [issueId] });
      toast.success('Issue assigned to sprint');
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to assign issue to sprint'));
    }
  };

  const handleMoveToBacklog = async (taskId) => {
    try {
      await sprintApi.moveTask(taskId, null);
      toast.success('Task moved back to backlog');
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to move task to backlog'));
    }
  };

  const handleTaskStatusChange = async (taskId, newStatus) => {
    try {
      await taskApi.updateStatus(taskId, { status: newStatus });
      window.dispatchEvent(new Event('devpulse:notifications-changed'));
      await loadSprints();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update task status'));
    }
  };

  const activeSprintSummary = board?.sprint;
  const sprintTasks = board?.tasks || [];
  const backlogTasks = board?.backlogTasks || [];
  const availableIssues = board?.availableIssues || [];
  const burndownPoints = board?.burndown?.points || [];

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Agile Sprint Management</h2>
          <p className="text-xs text-slate-500">
            Plan iterations, manage active sprint boards, allocate backlog tasks & issues, and inspect live burndown
          </p>
        </div>
        {canManage && (
          <button
            type="button"
            onClick={openCreateModal}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm self-start"
          >
            <Plus className="h-3.5 w-3.5" />
            New Sprint
          </button>
        )}
      </div>

      {/* Project Filter & Sprint Selector */}
      <Card className="p-4 space-y-3">
        <div className="flex flex-wrap items-center gap-3">
          <select
            aria-label="Filter sprints by project"
            value={selectedProjectId}
            onChange={(e) => {
              const val = e.target.value;
              setSelectedProjectId(val);
              setSelectedSprintId(null);
            }}
            className="px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
          >
            <option value="">All Accessible Projects</option>
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectKey} — {p.name}
              </option>
            ))}
          </select>

          {sprints.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {sprints.map((s) => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => {
                    setSelectedSprintId(s.id);
                    loadBoard(s.id);
                  }}
                  className={`inline-flex items-center gap-2 px-3 py-1.5 rounded-lg text-xs font-medium border transition-colors ${
                    selectedSprintId === s.id
                      ? 'bg-indigo-50 border-indigo-300 text-indigo-800'
                      : 'bg-white border-slate-200 text-slate-700 hover:bg-slate-50'
                  }`}
                >
                  <span>{s.name}</span>
                  <Badge value={s.status} className="text-[10px]" />
                </button>
              ))}
            </div>
          )}
        </div>
      </Card>

      <ErrorBanner message={error} onRetry={() => loadSprints()} />

      {loading ? (
        <SectionLoader label="Loading sprints..." />
      ) : sprints.length === 0 ? (
        <Card>
          <EmptyState
            icon={Flag}
            title="No sprints yet"
            description="Create a sprint to plan project tasks, track progress, and monitor burndown."
            action={
              canManage && (
                <button
                  type="button"
                  onClick={openCreateModal}
                  className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 text-white text-xs font-semibold"
                >
                  <Plus className="h-3.5 w-3.5" /> Create Sprint
                </button>
              )
            }
          />
        </Card>
      ) : boardLoading ? (
        <SectionLoader label="Loading sprint board and burndown..." />
      ) : activeSprintSummary && (
        <>
          {/* Sprint Header & Actions */}
          <Card className="p-5">
            <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
              <div className="space-y-1">
                <div className="flex items-center gap-2 flex-wrap">
                  <h3 className="text-base font-semibold text-slate-900">{activeSprintSummary.name}</h3>
                  <Badge value={activeSprintSummary.status} />
                  <span className="text-xs font-mono text-slate-500">{activeSprintSummary.projectKey}</span>
                </div>
                {activeSprintSummary.goal && (
                  <p className="text-xs text-slate-600">{activeSprintSummary.goal}</p>
                )}
                <p className="text-[11px] text-slate-500 flex items-center gap-1.5">
                  <Calendar className="h-3.5 w-3.5" />
                  {formatDate(activeSprintSummary.startDate)} → {formatDate(activeSprintSummary.endDate)}
                </p>
              </div>

              {canManage && (
                <div className="flex flex-wrap items-center gap-2">
                  {activeSprintSummary.status === 'PLANNED' && (
                    <button
                      type="button"
                      onClick={() => handleTransitionStatus(activeSprintSummary, 'ACTIVE')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold"
                    >
                      <Play className="h-3.5 w-3.5" /> Start Sprint
                    </button>
                  )}
                  {activeSprintSummary.status === 'ACTIVE' && (
                    <button
                      type="button"
                      onClick={() => handleTransitionStatus(activeSprintSummary, 'COMPLETED')}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold"
                    >
                      <CheckCircle2 className="h-3.5 w-3.5" /> Complete Sprint
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => openEditModal(activeSprintSummary)}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-slate-200 hover:bg-slate-50 text-xs font-medium text-slate-700"
                  >
                    <Pencil className="h-3.5 w-3.5" /> Edit
                  </button>
                  <button
                    type="button"
                    onClick={() => handleDeleteSprint(activeSprintSummary)}
                    className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg border border-slate-200 hover:bg-rose-50 hover:text-rose-700 text-xs font-medium text-slate-700"
                  >
                    <Trash2 className="h-3.5 w-3.5" /> Delete
                  </button>
                </div>
              )}
            </div>

            {/* Progress bar */}
            <div className="mt-4">
              <div className="flex items-center justify-between text-xs mb-1">
                <span className="font-medium text-slate-700">Sprint Progress</span>
                <span className="font-semibold text-indigo-700 tabular-nums">
                  {activeSprintSummary.completedTasks} / {activeSprintSummary.totalTasks} tasks ({activeSprintSummary.completionPercentage}%)
                </span>
              </div>
              <div className="h-2 w-full rounded-full bg-slate-100 overflow-hidden">
                <div
                  className="h-full bg-indigo-600 rounded-full transition-all"
                  style={{ width: `${Math.min(100, activeSprintSummary.completionPercentage)}%` }}
                />
              </div>
            </div>
          </Card>

          <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
            <StatCard
              label="Total Sprint Tasks"
              value={activeSprintSummary.totalTasks}
              subtext={`${activeSprintSummary.totalEstimatedHours}h estimated`}
              accent="indigo"
            />
            <StatCard
              label="Completed Work"
              value={activeSprintSummary.completedTasks}
              subtext={`${activeSprintSummary.completedEstimatedHours}h done`}
              accent="emerald"
            />
            <StatCard
              label="Remaining Work"
              value={activeSprintSummary.remainingTasks}
              subtext={`${activeSprintSummary.remainingEstimatedHours}h remaining`}
              accent="amber"
            />
            <StatCard
              label="Completion Rate"
              value={`${activeSprintSummary.completionPercentage}%`}
              subtext={`${activeSprintSummary.inProgressTasks} in progress`}
              accent="sky"
            />
          </div>

          {/* Sprint Burndown Chart */}
          <Card>
            <CardHeader
              title="Sprint Burndown Chart"
              subtitle="Remaining tasks vs ideal linear burndown computed from task history"
            />
            <div className="p-4 h-72">
              {burndownPoints.length === 0 ? (
                <EmptyState
                  icon={Flag}
                  title="No burndown data"
                  description="Assign tasks to this sprint to track burndown across sprint dates."
                />
              ) : (
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={burndownPoints}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                    <XAxis dataKey="date" tick={{ fontSize: 11 }} />
                    <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                    <Tooltip />
                    <Legend />
                    <Line
                      type="monotone"
                      dataKey="idealRemainingTasks"
                      name="Ideal Remaining"
                      stroke="#94a3b8"
                      strokeDasharray="5 5"
                      dot={false}
                    />
                    <Line
                      type="monotone"
                      dataKey="actualRemainingTasks"
                      name="Actual Remaining"
                      stroke="#4f46e5"
                      strokeWidth={2}
                      connectNulls={false}
                    />
                  </LineChart>
                </ResponsiveContainer>
              )}
            </div>
          </Card>

          {/* Active Sprint Board */}
          <Card>
            <CardHeader
              title="Sprint Board"
              subtitle={`${sprintTasks.length} task(s) currently in ${activeSprintSummary.name}`}
            />
            <div className="p-4 grid grid-cols-1 md:grid-cols-3 xl:grid-cols-5 gap-3">
              {TASK_STATUSES.map((colStatus) => {
                const colTasks = sprintTasks.filter((t) => t.status === colStatus);
                return (
                  <div key={colStatus} className="rounded-xl bg-slate-50 border border-slate-200/80 p-3 flex flex-col gap-2">
                    <div className="flex items-center justify-between">
                      <Badge value={colStatus} />
                      <span className="text-[11px] font-semibold text-slate-500">{colTasks.length}</span>
                    </div>
                    {colTasks.length === 0 ? (
                      <p className="text-[11px] text-slate-400 py-4 text-center">Empty</p>
                    ) : (
                      colTasks.map((task) => (
                        <div key={task.id} className="rounded-lg bg-white border border-slate-200 p-2.5 space-y-2 shadow-sm">
                          <p className="text-xs font-semibold text-slate-900">{task.title}</p>
                          <div className="flex items-center justify-between text-[11px] text-slate-500">
                            <span>{task.assigneeUsername ? `@${task.assigneeUsername}` : 'Unassigned'}</span>
                            <Badge value={task.priority} className="text-[10px]" />
                          </div>
                          <div className="flex items-center justify-between gap-1.5 pt-1 border-t border-slate-100">
                            <select
                              aria-label={`Status for ${task.title}`}
                              value={task.status}
                              onChange={(e) => handleTaskStatusChange(task.id, e.target.value)}
                              className="px-1.5 py-1 text-[11px] border border-slate-200 rounded bg-white flex-1"
                            >
                              {TASK_STATUSES.map((st) => (
                                <option key={st} value={st}>
                                  {st.replace(/_/g, ' ')}
                                </option>
                              ))}
                            </select>
                            {canManage && (
                              <button
                                type="button"
                                onClick={() => handleMoveToBacklog(task.id)}
                                title="Move to backlog"
                                className="px-2 py-1 text-[10px] font-medium rounded border border-slate-200 text-slate-600 hover:bg-slate-100"
                              >
                                Backlog
                              </button>
                            )}
                          </div>
                        </div>
                      ))
                    )}
                  </div>
                );
              })}
            </div>
          </Card>

          {/* Sprint Backlog & Project Issues */}
          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader
                title="Project Backlog Tasks"
                subtitle={`${backlogTasks.length} unassigned-to-sprint task(s) in ${activeSprintSummary.projectKey}`}
              />
              {backlogTasks.length === 0 ? (
                <EmptyState
                  icon={CheckCircle2}
                  title="Backlog is empty"
                  description="All project tasks are currently assigned to a sprint."
                />
              ) : (
                <div className="divide-y divide-slate-100">
                  {backlogTasks.map((task) => (
                    <div key={task.id} className="px-4 py-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="text-xs font-semibold text-slate-900 truncate">{task.title}</p>
                        <div className="flex items-center gap-2 mt-1">
                          <Badge value={task.priority} />
                          <Badge value={task.status} />
                          <span className="text-[11px] text-slate-500">
                            {task.assigneeUsername ? `@${task.assigneeUsername}` : 'Unassigned'}
                          </span>
                        </div>
                      </div>
                      {canManage && (
                        <button
                          type="button"
                          onClick={() => handleAssignTaskToSprint(task.id)}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-indigo-50 hover:bg-indigo-100 text-indigo-700 text-xs font-semibold shrink-0"
                        >
                          Add <ArrowRight className="h-3 w-3" />
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </Card>

            <Card>
              <CardHeader
                title="Available Project Issues"
                subtitle="Assign open project issues directly into this sprint"
              />
              {availableIssues.length === 0 ? (
                <EmptyState
                  icon={CheckCircle2}
                  title="No unassigned issues"
                  description="All issues for this project are already linked in the sprint."
                />
              ) : (
                <div className="divide-y divide-slate-100">
                  {availableIssues.map((issue) => (
                    <div key={issue.id} className="px-4 py-3 flex items-center justify-between gap-3">
                      <div className="min-w-0">
                        <p className="text-xs font-semibold text-slate-900 truncate">
                          <span className="font-mono text-indigo-600 mr-1.5">{issue.issueKey}</span>
                          {issue.title}
                        </p>
                        <div className="flex items-center gap-2 mt-1">
                          <Badge value={issue.priority} />
                          <Badge value={issue.status} />
                        </div>
                      </div>
                      {canManage && (
                        <button
                          type="button"
                          onClick={() => handleAssignIssueToSprint(issue.id)}
                          className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-indigo-50 hover:bg-indigo-100 text-indigo-700 text-xs font-semibold shrink-0"
                        >
                          Add Issue <ArrowRight className="h-3 w-3" />
                        </button>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </Card>
          </div>
        </>
      )}

      {/* Create / Edit Sprint Modal */}
      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editingSprint ? `Edit Sprint — ${editingSprint.name}` : 'Create New Sprint'}
      >
        <form onSubmit={handleSaveSprint} className="space-y-4">
          <ErrorBanner message={formError} />

          {!editingSprint && (
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Project *</label>
              <select
                aria-label="Sprint Project"
                value={form.projectId}
                onChange={(e) => setForm((f) => ({ ...f, projectId: e.target.value }))}
                className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
              >
                <option value="">Select project...</option>
                {projects.map((p) => (
                  <option key={p.id} value={p.id}>
                    {p.projectKey} — {p.name}
                  </option>
                ))}
              </select>
            </div>
          )}

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">Sprint Name *</label>
            <input
              aria-label="Sprint Name"
              type="text"
              value={form.name}
              onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
              placeholder="e.g. Sprint 1 — Authentication & Notifications"
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg"
            />
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">Sprint Goal</label>
            <textarea
              aria-label="Sprint Goal"
              rows={2}
              value={form.goal}
              onChange={(e) => setForm((f) => ({ ...f, goal: e.target.value }))}
              placeholder="Deliver real-time notifications and workload distribution analytics"
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg"
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Start Date *</label>
              <input
                aria-label="Start Date"
                type="date"
                value={form.startDate}
                onChange={(e) => setForm((f) => ({ ...f, startDate: e.target.value }))}
                className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">End Date *</label>
              <input
                aria-label="End Date"
                type="date"
                value={form.endDate}
                onChange={(e) => setForm((f) => ({ ...f, endDate: e.target.value }))}
                className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-medium text-slate-700 mb-1">Initial Status</label>
            <select
              aria-label="Sprint Status"
              value={form.status}
              onChange={(e) => setForm((f) => ({ ...f, status: e.target.value }))}
              className="w-full px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            >
              <option value="PLANNED">PLANNED</option>
              <option value="ACTIVE">ACTIVE</option>
              <option value="COMPLETED">COMPLETED</option>
            </select>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setModalOpen(false)}
              className="px-3.5 py-2 rounded-lg border border-slate-300 text-xs font-medium text-slate-700 hover:bg-slate-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 disabled:opacity-60 text-white text-xs font-semibold"
            >
              {saving ? 'Saving...' : editingSprint ? 'Save Sprint' : 'Create Sprint'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
