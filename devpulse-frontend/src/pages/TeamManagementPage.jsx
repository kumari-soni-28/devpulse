import { useCallback, useEffect, useState } from 'react';
import { Github, Mail, Search, ShieldAlert, Trash2, UserPlus, Users } from 'lucide-react';
import { projectApi, teamApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';

const ALL_ROLES = ['ADMIN', 'PROJECT_MANAGER', 'DEVELOPER'];
const ASSIGNABLE_PROJECT_ROLES = ['PROJECT_MANAGER', 'TECH_LEAD', 'DEVELOPER', 'QA_ENGINEER', 'VIEWER'];

export default function TeamManagementPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [membersPage, setMembersPage] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [projects, setProjects] = useState([]);
  const [allUsers, setAllUsers] = useState([]);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [projectFilter, setProjectFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Add Member modal
  const [addOpen, setAddOpen] = useState(false);
  const [addForm, setAddForm] = useState({ projectId: '', userId: '', projectRole: 'DEVELOPER' });
  const [adding, setAdding] = useState(false);

  // Confirm removal modal
  const [confirmRemove, setConfirmRemove] = useState(null);
  const [removing, setRemoving] = useState(false);

  const loadTeam = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [teamRes, projRes] = await Promise.all([
        teamApi.listMembers({
          page,
          size: 12,
          search: search || undefined,
          role: roleFilter || undefined,
          projectId: projectFilter || undefined,
          active: statusFilter === '' ? undefined : statusFilter === 'ACTIVE',
        }),
        projectApi.list({ page: 0, size: 100 }),
      ]);
      setMembersPage(teamRes || { content: [], page: 0, totalPages: 0, totalElements: 0 });
      const projList = projRes?.content || [];
      setProjects(projList);
      setAddForm((prev) => ({
        ...prev,
        projectId: prev.projectId || (projList[0]?.id ? String(projList[0].id) : ''),
      }));
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load team directory'));
    } finally {
      setLoading(false);
    }
  }, [page, search, roleFilter, projectFilter, statusFilter]);

  useEffect(() => {
    loadTeam();
  }, [loadTeam]);

  const openAddModal = async () => {
    setAddOpen(true);
    try {
      const res = await teamApi.listMembers({ page: 0, size: 100, active: true });
      const usersList = res?.content || [];
      setAllUsers(usersList);
      setAddForm((prev) => ({
        projectId: prev.projectId || (projects[0]?.id ? String(projects[0].id) : ''),
        userId: prev.userId || (usersList[0]?.userId ? String(usersList[0].userId) : ''),
        projectRole: prev.projectRole || 'DEVELOPER',
      }));
    } catch (err) {
      toast.error(getErrorMessage(err, 'Unable to load available users'));
    }
  };

  const handleAddMember = async (e) => {
    e.preventDefault();
    if (!addForm.projectId || !addForm.userId) {
      toast.error('Please select both a project and a user');
      return;
    }
    setAdding(true);
    try {
      await projectApi.addMember(addForm.projectId, {
        userId: Number(addForm.userId),
        projectRole: addForm.projectRole,
      });
      toast.success('Member added to project');
      setAddOpen(false);
      loadTeam();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to add member to project'));
    } finally {
      setAdding(false);
    }
  };

  const handleConfirmRemove = async () => {
    if (!confirmRemove) return;
    setRemoving(true);
    try {
      await projectApi.removeMember(confirmRemove.projectId, confirmRemove.userId);
      toast.success(`Removed ${confirmRemove.memberName} from ${confirmRemove.projectKey}`);
      setConfirmRemove(null);
      loadTeam();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to remove member from project'));
    } finally {
      setRemoving(false);
    }
  };

  const members = membersPage.content || [];

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Team Management</h2>
          <p className="text-xs text-slate-500">
            Browse engineering team members, assigned roles, membership status, and project allocations.
          </p>
        </div>
        {canManage && (
          <button
            type="button"
            onClick={openAddModal}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
          >
            <UserPlus className="h-4 w-4" />
            Add Member to Project
          </button>
        )}
      </div>

      {/* Filters */}
      <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
            placeholder="Search by name, username, or email..."
            className="w-full pl-9 pr-3 py-1.5 text-sm border border-slate-200 rounded-lg"
          />
        </div>
        <select
          aria-label="Filter by role"
          value={roleFilter}
          onChange={(e) => {
            setPage(0);
            setRoleFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Roles</option>
          {ALL_ROLES.map((r) => (
            <option key={r} value={r}>
              {r.replace(/_/g, ' ')}
            </option>
          ))}
        </select>
        <select
          aria-label="Filter by project"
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
          aria-label="Filter by status"
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Statuses</option>
          <option value="ACTIVE">Active</option>
          <option value="INACTIVE">Inactive</option>
        </select>
      </Card>

      <ErrorBanner message={error} onRetry={loadTeam} />

      <Card>
        <CardHeader
          title="Team Directory"
          subtitle={`${membersPage.totalElements || 0} member(s) matching filters`}
        />
        {loading ? (
          <SectionLoader label="Loading team members..." />
        ) : members.length === 0 ? (
          <EmptyState
            icon={Users}
            title="No team members found"
            description="Adjust your search or role/project filters to view team members."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-5 py-3">Member</th>
                    <th className="px-5 py-3">Platform Role</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3">Assigned Projects</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {members.map((m) => (
                    <tr key={m.userId} className="hover:bg-slate-50/80 align-top">
                      <td className="px-5 py-3.5">
                        <div className="flex items-start gap-3">
                          <div className="h-9 w-9 rounded-full bg-indigo-50 text-indigo-700 font-semibold text-xs flex items-center justify-center shrink-0">
                            {(m.fullName || m.username || 'U').slice(0, 2).toUpperCase()}
                          </div>
                          <div className="min-w-0">
                            <p className="font-semibold text-slate-900">{m.fullName}</p>
                            <p className="text-xs text-slate-500 flex items-center gap-1.5">
                              <span>@{m.username}</span>
                              {m.jobTitle && <span>· {m.jobTitle}</span>}
                            </p>
                            <p className="text-xs text-slate-500 flex items-center gap-1 mt-0.5">
                              <Mail className="h-3 w-3 text-slate-400" />
                              {m.email}
                            </p>
                            {m.githubUsername && (
                              <span className="inline-flex items-center gap-1 text-[11px] text-slate-600 mt-1">
                                <Github className="h-3 w-3" /> @{m.githubUsername}
                              </span>
                            )}
                          </div>
                        </div>
                      </td>
                      <td className="px-5 py-3.5">
                        <div className="flex flex-wrap gap-1.5">
                          {(m.roles || []).map((r) => (
                            <Badge key={r} value={r} />
                          ))}
                        </div>
                      </td>
                      <td className="px-5 py-3.5">
                        <Badge value={m.membershipStatus || (m.active ? 'ACTIVE' : 'INACTIVE')} />
                      </td>
                      <td className="px-5 py-3.5">
                        {(m.assignedProjects || []).length === 0 ? (
                          <span className="text-xs text-slate-400">No assigned projects</span>
                        ) : (
                          <div className="flex flex-wrap gap-1.5">
                            {m.assignedProjects.map((proj) => (
                              <span
                                key={`${m.userId}-${proj.projectId}`}
                                className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg bg-slate-100 border border-slate-200/80 text-xs text-slate-700"
                              >
                                <span className="font-mono font-semibold text-indigo-700">{proj.projectKey}</span>
                                <span className="text-slate-500">· {proj.projectRole.replace(/_/g, ' ')}</span>
                                {canManage && proj.projectRole !== 'OWNER' && (
                                  <button
                                    type="button"
                                    aria-label={`Remove ${m.fullName} from ${proj.projectKey}`}
                                    onClick={() =>
                                      setConfirmRemove({
                                        userId: m.userId,
                                        memberName: m.fullName,
                                        projectId: proj.projectId,
                                        projectKey: proj.projectKey,
                                        projectName: proj.projectName,
                                      })
                                    }
                                    className="text-slate-400 hover:text-rose-600 ml-0.5"
                                    title="Remove from project"
                                  >
                                    <Trash2 className="h-3 w-3" />
                                  </button>
                                )}
                              </span>
                            ))}
                          </div>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination
              page={membersPage.page}
              totalPages={membersPage.totalPages}
              totalElements={membersPage.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </Card>

      {/* Add Member to Project Modal */}
      <Modal
        open={addOpen}
        onClose={() => setAddOpen(false)}
        title="Add Member to Project"
        subtitle="Assign an existing active user to a DevPulse project with a project role."
      >
        <form onSubmit={handleAddMember} className="space-y-4">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Project *</label>
            <select
              aria-label="Select project"
              value={addForm.projectId}
              onChange={(e) => setAddForm((prev) => ({ ...prev, projectId: e.target.value }))}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              required
            >
              <option value="">Select a project...</option>
              {projects.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.projectKey} — {p.name}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Team Member *</label>
            <select
              aria-label="Select team member"
              value={addForm.userId}
              onChange={(e) => setAddForm((prev) => ({ ...prev, userId: e.target.value }))}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              required
            >
              <option value="">Select user...</option>
              {allUsers.map((u) => (
                <option key={u.userId} value={u.userId}>
                  {u.fullName} (@{u.username}) — {u.email}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Project Role *</label>
            <select
              aria-label="Select project role"
              value={addForm.projectRole}
              onChange={(e) => setAddForm((prev) => ({ ...prev, projectRole: e.target.value }))}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
            >
              {ASSIGNABLE_PROJECT_ROLES.map((role) => (
                <option key={role} value={role}>
                  {role.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setAddOpen(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={adding}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {adding ? 'Adding...' : 'Add Member'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Confirm Removal Modal */}
      <Modal
        open={Boolean(confirmRemove)}
        onClose={() => setConfirmRemove(null)}
        title="Confirm Member Removal"
        subtitle={confirmRemove ? `${confirmRemove.projectKey} — ${confirmRemove.projectName}` : ''}
      >
        <div className="space-y-4">
          <div className="flex items-start gap-3 rounded-lg bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900">
            <ShieldAlert className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
            <p>
              Remove <strong>{confirmRemove?.memberName}</strong> from project{' '}
              <strong>{confirmRemove?.projectKey}</strong>? They will immediately lose access to this project&apos;s repositories, issues, and analytics.
            </p>
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setConfirmRemove(null)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="button"
              disabled={removing}
              onClick={handleConfirmRemove}
              className="px-4 py-2 text-xs font-semibold text-white bg-rose-600 hover:bg-rose-700 rounded-lg disabled:opacity-60"
            >
              {removing ? 'Removing...' : 'Confirm Remove'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
