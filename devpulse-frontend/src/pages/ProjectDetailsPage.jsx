import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ArrowLeft, Camera, GitBranch, HeartPulse, Trash2, UserPlus, Users } from 'lucide-react';
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { issueApi, projectApi, repositoryApi, taskApi, userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import { formatDate, formatDateTime } from '../utils/formatters';

const PROJECT_ROLES = ['OWNER', 'PROJECT_MANAGER', 'TECH_LEAD', 'DEVELOPER', 'QA_ENGINEER', 'VIEWER'];

const HEALTH_BADGE_VARIANTS = {
  HEALTHY: 'emerald',
  AT_RISK: 'amber',
  CRITICAL: 'rose',
  INSUFFICIENT_DATA: 'neutral',
};

export default function ProjectDetailsPage() {
  const { id } = useParams();
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [project, setProject] = useState(null);
  const [health, setHealth] = useState(null);
  const [members, setMembers] = useState([]);
  const [repos, setRepos] = useState([]);
  const [issues, setIssues] = useState([]);
  const [tasks, setTasks] = useState([]);
  const [memberTotal, setMemberTotal] = useState(0);
  const [repoTotal, setRepoTotal] = useState(0);
  const [issueTotal, setIssueTotal] = useState(0);
  const [taskTotal, setTaskTotal] = useState(0);
  const [allUsers, setAllUsers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [capturingSnapshot, setCapturingSnapshot] = useState(false);
  const [error, setError] = useState('');

  const [memberModal, setMemberModal] = useState(false);
  const [selectedUserId, setSelectedUserId] = useState('');
  const [selectedRole, setSelectedRole] = useState('DEVELOPER');
  const [savingMember, setSavingMember] = useState(false);

  const loadProjectDetails = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [proj, healthRes, memRes, repoRes, issRes, taskRes, userRes] = await Promise.all([
        projectApi.getById(id),
        projectApi.getHealth(id),
        projectApi.getMembers(id, { page: 0, size: 50 }),
        repositoryApi.list({ projectId: id, page: 0, size: 50 }),
        issueApi.list({ projectId: id, page: 0, size: 10 }),
        taskApi.list({ projectId: id, page: 0, size: 10 }),
        userApi.list({ page: 0, size: 100 }),
      ]);
      setProject(proj);
      setHealth(healthRes);
      setMembers(memRes.content || []);
      setRepos(repoRes.content || []);
      setIssues(issRes.content || []);
      setTasks(taskRes.content || []);
      setMemberTotal(memRes.totalElements ?? (memRes.content || []).length);
      setRepoTotal(repoRes.totalElements ?? (repoRes.content || []).length);
      setIssueTotal(issRes.totalElements ?? (issRes.content || []).length);
      setTaskTotal(taskRes.totalElements ?? (taskRes.content || []).length);
      setAllUsers(userRes.content || []);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load project details'));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadProjectDetails();
  }, [loadProjectDetails]);

  const handleCaptureSnapshot = async () => {
    setCapturingSnapshot(true);
    try {
      const updated = await projectApi.captureHealthSnapshot(id);
      setHealth(updated);
      toast.success('Project health snapshot recorded');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to capture health snapshot'));
    } finally {
      setCapturingSnapshot(false);
    }
  };

  const handleAddMember = async (e) => {
    e.preventDefault();
    if (!selectedUserId) return;
    setSavingMember(true);
    try {
      await projectApi.addMember(id, { userId: Number(selectedUserId), projectRole: selectedRole });
      toast.success('Team member added to project');
      setMemberModal(false);
      setSelectedUserId('');
      loadProjectDetails();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to add team member'));
    } finally {
      setSavingMember(false);
    }
  };

  const handleRoleUpdate = async (userId, newRole) => {
    try {
      await projectApi.updateMemberRole(id, userId, newRole);
      toast.success('Member role updated');
      loadProjectDetails();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update member role'));
    }
  };

  const handleRemoveMember = async (member) => {
    if (!window.confirm(`Remove ${member.fullName} from this project?`)) return;
    try {
      await projectApi.removeMember(id, member.userId);
      toast.success('Member removed');
      loadProjectDetails();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to remove member'));
    }
  };

  if (loading) return <SectionLoader label="Loading project workspace..." />;
  if (error) return <ErrorBanner message={error} onRetry={loadProjectDetails} />;
  if (!project) return null;

  const existingMemberIds = new Set(members.map((m) => m.userId));
  const availableUsers = allUsers.filter((u) => !existingMemberIds.has(u.id));
  const historyData = (health?.history || []).map((h) => ({
    recordedAt: formatDate(h.recordedAt),
    score: h.score,
  }));

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <Link to="/projects" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-800 mb-2">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Projects
          </Link>
          <div className="flex items-center gap-2.5">
            <span className="px-2 py-0.5 rounded-md bg-indigo-50 text-indigo-700 font-mono text-xs font-semibold">
              {project.projectKey}
            </span>
            <h2 className="text-xl font-bold text-slate-900">{project.name}</h2>
            <Badge value={project.status} />
          </div>
          {project.description && <p className="text-sm text-slate-600 mt-1">{project.description}</p>}
        </div>
        <div className="text-xs text-slate-500">
          Owner: <strong className="text-slate-800">{project.ownerFullName}</strong> · Target:{' '}
          <strong className="text-slate-800">{formatDate(project.targetEndDate)}</strong>
        </div>
      </div>

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <StatCard
          label="Smart Health Score"
          value={health?.insufficientData ? 'N/A' : `${health?.score ?? 0}/100`}
          subtext={health?.healthStatus?.replace(/_/g, ' ')}
          icon={HeartPulse}
          accent={health?.healthStatus === 'HEALTHY' ? 'emerald' : health?.healthStatus === 'AT_RISK' ? 'amber' : 'rose'}
        />
        <StatCard label="Team Members" value={memberTotal} icon={Users} accent="indigo" />
        <StatCard label="Connected Repos" value={repoTotal} icon={GitBranch} accent="sky" />
        <StatCard label="Tracked Issues / Tasks" value={`${issueTotal} / ${taskTotal}`} accent="violet" />
      </div>

      {/* Smart Project Health Score Breakdown & Trend */}
      {health && (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
          <Card className="lg:col-span-2">
            <CardHeader
              title="Smart Project Health Breakdown"
              subtitle={health.summaryExplanation}
              action={
                <div className="flex items-center gap-2">
                  <Badge variant={HEALTH_BADGE_VARIANTS[health.healthStatus] || 'neutral'}>
                    {health.healthStatus.replace(/_/g, ' ')}
                  </Badge>
                  {canManage && (
                    <button
                      type="button"
                      disabled={capturingSnapshot}
                      onClick={handleCaptureSnapshot}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold hover:bg-indigo-700 disabled:opacity-60"
                    >
                      <Camera className="h-3.5 w-3.5" />
                      {capturingSnapshot ? 'Saving...' : 'Capture Snapshot'}
                    </button>
                  )}
                </div>
              }
            />
            <div className="p-5 space-y-4">
              <div className="space-y-3">
                {health.contributions.map((m) => (
                  <div key={m.key} className="space-y-1">
                    <div className="flex items-center justify-between text-xs">
                      <div>
                        <span className="font-semibold text-slate-800">{m.label}</span>
                        <span className="text-slate-400 ml-2">(weight {m.weightPercent}%)</span>
                      </div>
                      <div className="flex items-center gap-3 tabular-nums">
                        <span className="text-slate-500">{m.rawValue}</span>
                        <span className="font-semibold text-slate-900">
                          {m.dataAvailable ? `${Math.round(m.normalizedScore)}%` : 'Excluded'}
                        </span>
                      </div>
                    </div>
                    <div className="h-2 bg-slate-100 rounded-full overflow-hidden">
                      <div
                        className={`h-full rounded-full ${
                          !m.dataAvailable
                            ? 'bg-slate-300'
                            : m.normalizedScore >= 75
                              ? 'bg-emerald-500'
                              : m.normalizedScore >= 50
                                ? 'bg-amber-500'
                                : 'bg-rose-500'
                        }`}
                        style={{ width: `${m.dataAvailable ? Math.min(100, m.normalizedScore) : 0}%` }}
                      />
                    </div>
                    <p className="text-[11px] text-slate-500">{m.explanation}</p>
                  </div>
                ))}
              </div>

              {health.recommendations?.length > 0 && (
                <div className="rounded-xl bg-slate-50 border border-slate-200/80 p-3.5">
                  <p className="text-xs font-semibold text-slate-800 mb-1.5">Actionable Recommendations</p>
                  <ul className="list-disc pl-4 space-y-1 text-xs text-slate-600">
                    {health.recommendations.map((rec, idx) => (
                      <li key={idx}>{rec}</li>
                    ))}
                  </ul>
                </div>
              )}
            </div>
          </Card>

          <Card>
            <CardHeader title="Health Score Trend" subtitle="Historical snapshots over time" />
            <div className="p-4 h-72">
              {historyData.length > 0 ? (
                <ResponsiveContainer width="100%" height="100%">
                  <LineChart data={historyData}>
                    <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                    <XAxis dataKey="recordedAt" tick={{ fontSize: 11, fill: '#64748b' }} />
                    <YAxis domain={[0, 100]} tick={{ fontSize: 11, fill: '#64748b' }} />
                    <Tooltip />
                    <Line type="monotone" dataKey="score" name="Health Score" stroke="#4f46e5" strokeWidth={2} dot={{ r: 3 }} />
                  </LineChart>
                </ResponsiveContainer>
              ) : (
                <EmptyState
                  icon={HeartPulse}
                  title="No historical snapshots yet"
                  description="Capture a snapshot to start tracking project health score trends over time."
                />
              )}
            </div>
            {health.history?.length > 0 && (
              <div className="px-4 pb-3 text-[11px] text-slate-500">
                Latest snapshot: {formatDateTime(health.history[health.history.length - 1].recordedAt)}
              </div>
            )}
          </Card>
        </div>
      )}

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <Card>
          <CardHeader
            title="Project Team"
            subtitle="Assigned members and project roles"
            action={
              canManage && (
                <button
                  type="button"
                  onClick={() => setMemberModal(true)}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-semibold hover:bg-indigo-700"
                >
                  <UserPlus className="h-3.5 w-3.5" />
                  Add Member
                </button>
              )
            }
          />
          {members.length === 0 ? (
            <EmptyState icon={Users} title="No members" />
          ) : (
            <div className="divide-y divide-slate-100">
              {members.map((m) => (
                <div key={m.id} className="px-5 py-3 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <p className="text-sm font-medium text-slate-900 truncate">{m.fullName}</p>
                    <p className="text-xs text-slate-500 truncate">
                      @{m.username} · {m.email}
                    </p>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    {canManage && m.projectRole !== 'OWNER' ? (
                      <select
                        value={m.projectRole}
                        onChange={(e) => handleRoleUpdate(m.userId, e.target.value)}
                        className="px-2 py-1 text-xs border border-slate-200 rounded-md bg-white"
                      >
                        {PROJECT_ROLES.filter((r) => r !== 'OWNER').map((r) => (
                          <option key={r} value={r}>
                            {r.replace(/_/g, ' ')}
                          </option>
                        ))}
                      </select>
                    ) : (
                      <Badge value={m.projectRole} />
                    )}
                    {canManage && m.projectRole !== 'OWNER' && (
                      <button
                        type="button"
                        onClick={() => handleRemoveMember(m)}
                        className="p-1 text-slate-400 hover:text-rose-600 rounded"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    )}
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card>
          <CardHeader
            title="Connected Repositories"
            subtitle="GitHub repositories linked to this project"
            action={
              <Link to="/repositories" className="text-xs font-semibold text-indigo-600 hover:text-indigo-700">
                Manage Repos
              </Link>
            }
          />
          {repos.length === 0 ? (
            <EmptyState icon={GitBranch} title="No repositories linked" description="Connect a GitHub repository to sync commits and PRs." />
          ) : (
            <div className="divide-y divide-slate-100">
              {repos.map((r) => (
                <div key={r.id} className="px-5 py-3 flex items-center justify-between gap-3">
                  <div className="min-w-0">
                    <Link to={`/repositories/${r.id}`} className="text-sm font-semibold text-slate-900 hover:text-indigo-600 truncate block">
                      {r.fullName}
                    </Link>
                    <p className="text-xs text-slate-500">
                      {r.primaryLanguage || 'Unknown'} · {r.starsCount} stars · branch <span className="font-mono">{r.defaultBranch}</span>
                    </p>
                  </div>
                  <Badge value={r.syncStatus} />
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <Card>
          <CardHeader
            title="Recent Project Issues"
            action={
              <Link to="/issues" className="text-xs font-semibold text-indigo-600 hover:text-indigo-700">
                All Issues
              </Link>
            }
          />
          {issues.length === 0 ? (
            <EmptyState title="No issues in this project" />
          ) : (
            <div className="divide-y divide-slate-100">
              {issues.map((iss) => (
                <div key={iss.id} className="px-5 py-3 flex items-center justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <span className="font-mono font-semibold text-indigo-600 mr-2">{iss.issueKey}</span>
                    <span className="font-medium text-slate-900">{iss.title}</span>
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    {iss.overdue && <Badge variant="rose">OVERDUE</Badge>}
                    <Badge value={iss.priority} />
                    <Badge value={iss.status} />
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card>
          <CardHeader
            title="Project Tasks"
            action={
              <Link to="/tasks" className="text-xs font-semibold text-indigo-600 hover:text-indigo-700">
                All Tasks
              </Link>
            }
          />
          {tasks.length === 0 ? (
            <EmptyState title="No tasks in this project" />
          ) : (
            <div className="divide-y divide-slate-100">
              {tasks.map((t) => (
                <div key={t.id} className="px-5 py-3 flex items-center justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <p className="font-medium text-slate-900 truncate">{t.title}</p>
                    <p className="text-slate-500">Due: {formatDate(t.dueDate)}</p>
                  </div>
                  <div className="flex items-center gap-1.5 shrink-0">
                    {t.overdue && <Badge variant="rose">OVERDUE</Badge>}
                    <Badge value={t.status} />
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>

      <Modal open={memberModal} onClose={() => setMemberModal(false)} title="Add Project Member">
        <form onSubmit={handleAddMember} className="space-y-4">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Select User *</label>
            <select
              value={selectedUserId}
              onChange={(e) => setSelectedUserId(e.target.value)}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              required
            >
              <option value="">Choose a user...</option>
              {availableUsers.map((u) => (
                <option key={u.id} value={u.id}>
                  {u.fullName} (@{u.username})
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Project Role *</label>
            <select
              value={selectedRole}
              onChange={(e) => setSelectedRole(e.target.value)}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
            >
              {PROJECT_ROLES.filter((r) => r !== 'OWNER').map((r) => (
                <option key={r} value={r}>
                  {r.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setMemberModal(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={savingMember}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {savingMember ? 'Adding...' : 'Add Member'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
