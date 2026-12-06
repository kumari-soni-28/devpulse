import { useCallback, useEffect, useState } from 'react';
import { CheckCircle2, Search, Shield, ShieldAlert, UserCheck, UserX } from 'lucide-react';
import { activityApi, adminApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatRelativeTime } from '../utils/formatters';

const ALL_ROLES = ['ADMIN', 'PROJECT_MANAGER', 'DEVELOPER'];
const AUDIT_ACTIONS = [
  'ROLES_UPDATED',
  'USER_ACTIVATED',
  'USER_DEACTIVATED',
  'MEMBER_ADDED',
  'MEMBER_ROLE_UPDATED',
  'MEMBER_REMOVED',
  'UNAUTHORIZED_ACCESS',
];

export default function AdminUsersPage() {
  const { user: currentUser } = useAuth();
  const toast = useToast();

  const [activeTab, setActiveTab] = useState('users');

  // Users state
  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Pending confirmation dialog for sensitive role or activation changes
  const [pendingAction, setPendingAction] = useState(null);
  const [submitting, setSubmitting] = useState(false);

  // Audit logs state
  const [auditData, setAuditData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [auditPage, setAuditPage] = useState(0);
  const [auditActionFilter, setAuditActionFilter] = useState('');
  const [auditLoading, setAuditLoading] = useState(false);
  const [auditError, setAuditError] = useState('');

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await adminApi.listUsers({
        page,
        size: 12,
        search: search || undefined,
        role: roleFilter || undefined,
        active: statusFilter === '' ? undefined : statusFilter === 'ACTIVE',
      });
      setData(res || { content: [], page: 0, totalPages: 0, totalElements: 0 });
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load admin user directory'));
    } finally {
      setLoading(false);
    }
  }, [page, search, roleFilter, statusFilter]);

  const loadAuditLogs = useCallback(async () => {
    setAuditLoading(true);
    setAuditError('');
    try {
      const res = await activityApi.list({
        page: auditPage,
        size: 15,
        action: auditActionFilter || undefined,
      });
      setAuditData(res || { content: [], page: 0, totalPages: 0, totalElements: 0 });
    } catch (err) {
      setAuditError(getErrorMessage(err, 'Failed to load audit logs'));
    } finally {
      setAuditLoading(false);
    }
  }, [auditPage, auditActionFilter]);

  useEffect(() => {
    loadUsers();
  }, [loadUsers]);

  useEffect(() => {
    if (activeTab === 'audit') {
      loadAuditLogs();
    }
  }, [activeTab, loadAuditLogs]);

  const handleConfirmAction = async () => {
    if (!pendingAction) return;
    setSubmitting(true);
    try {
      if (pendingAction.type === 'ROLE') {
        await adminApi.updateUserRole(pendingAction.user.userId, { role: pendingAction.nextRole });
        toast.success(`Updated role for ${pendingAction.user.fullName} to ${pendingAction.nextRole.replace(/_/g, ' ')}`);
      } else if (pendingAction.type === 'STATUS') {
        await adminApi.updateUserStatus(pendingAction.user.userId, pendingAction.nextActive);
        toast.success(
          pendingAction.nextActive
            ? `Activated ${pendingAction.user.fullName}`
            : `Deactivated ${pendingAction.user.fullName}`
        );
      }
      setPendingAction(null);
      loadUsers();
      if (activeTab === 'audit') {
        loadAuditLogs();
      }
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to apply user update'));
    } finally {
      setSubmitting(false);
    }
  };

  const users = data.content || [];

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Admin User &amp; Access Management</h2>
          <p className="text-xs text-slate-500">
            Manage platform roles, account activation state, project memberships, and security audit logs.
          </p>
        </div>

        <div className="inline-flex rounded-lg border border-slate-200 bg-white p-0.5 text-xs font-semibold">
          <button
            type="button"
            onClick={() => setActiveTab('users')}
            className={`px-3 py-1.5 rounded-md transition-colors ${
              activeTab === 'users' ? 'bg-indigo-600 text-white' : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Users &amp; Roles
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('audit')}
            className={`px-3 py-1.5 rounded-md transition-colors ${
              activeTab === 'audit' ? 'bg-indigo-600 text-white' : 'text-slate-600 hover:text-slate-900'
            }`}
          >
            Security Audit Logs
          </button>
        </div>
      </div>

      {activeTab === 'users' ? (
        <>
          <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="relative">
              <Search className="h-4 w-4 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={search}
                onChange={(e) => {
                  setPage(0);
                  setSearch(e.target.value);
                }}
                placeholder="Search users by name, username, or email..."
                className="w-full pl-9 pr-3 py-1.5 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <select
              aria-label="Filter users by role"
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
              aria-label="Filter users by status"
              value={statusFilter}
              onChange={(e) => {
                setPage(0);
                setStatusFilter(e.target.value);
              }}
              className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
            >
              <option value="">All Statuses</option>
              <option value="ACTIVE">Active Users</option>
              <option value="INACTIVE">Deactivated Users</option>
            </select>
          </Card>

          <ErrorBanner message={error} onRetry={loadUsers} />

          <Card>
            <CardHeader
              title="Platform Users"
              subtitle={`${data.totalElements || 0} account(s) registered`}
            />
            {loading ? (
              <SectionLoader label="Loading users..." />
            ) : users.length === 0 ? (
              <EmptyState icon={Shield} title="No users found" description="No user accounts match the current filters." />
            ) : (
              <>
                <div className="overflow-x-auto">
                  <table className="w-full text-left border-collapse">
                    <thead>
                      <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                        <th className="px-5 py-3">User</th>
                        <th className="px-5 py-3">Status</th>
                        <th className="px-5 py-3">Role Assignment</th>
                        <th className="px-5 py-3">Project Memberships</th>
                        <th className="px-5 py-3 text-right">Actions</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100 text-sm">
                      {users.map((u) => {
                        const primaryRole = (u.roles || [])[0] || 'DEVELOPER';
                        const isSelf = currentUser?.id === u.userId;
                        return (
                          <tr key={u.userId} className="hover:bg-slate-50/80 align-top">
                            <td className="px-5 py-3.5">
                              <p className="font-semibold text-slate-900">{u.fullName}</p>
                              <p className="text-xs text-slate-500">
                                @{u.username} · {u.email}
                              </p>
                            </td>
                            <td className="px-5 py-3.5">
                              <Badge value={u.active ? 'ACTIVE' : 'INACTIVE'} />
                            </td>
                            <td className="px-5 py-3.5">
                              <select
                                aria-label={`Assign role for ${u.fullName}`}
                                value={primaryRole}
                                disabled={isSelf}
                                onChange={(e) => {
                                  const nextRole = e.target.value;
                                  if (nextRole !== primaryRole) {
                                    setPendingAction({ type: 'ROLE', user: u, nextRole });
                                  }
                                }}
                                className="px-2.5 py-1.5 text-xs font-medium border border-slate-200 rounded-lg bg-white disabled:opacity-60"
                              >
                                {ALL_ROLES.map((r) => (
                                  <option key={r} value={r}>
                                    {r.replace(/_/g, ' ')}
                                  </option>
                                ))}
                              </select>
                            </td>
                            <td className="px-5 py-3.5">
                              {(u.assignedProjects || []).length === 0 ? (
                                <span className="text-xs text-slate-400">None</span>
                              ) : (
                                <div className="flex flex-wrap gap-1.5">
                                  {u.assignedProjects.map((proj) => (
                                    <span
                                      key={`${u.userId}-${proj.projectId}`}
                                      className="inline-flex items-center gap-1 px-2 py-0.5 rounded bg-slate-100 text-[11px] text-slate-700"
                                    >
                                      <span className="font-mono font-semibold text-indigo-700">{proj.projectKey}</span>
                                      <span className="text-slate-500">({proj.projectRole.replace(/_/g, ' ')})</span>
                                    </span>
                                  ))}
                                </div>
                              )}
                            </td>
                            <td className="px-5 py-3.5 text-right">
                              <button
                                type="button"
                                disabled={isSelf}
                                onClick={() =>
                                  setPendingAction({
                                    type: 'STATUS',
                                    user: u,
                                    nextActive: !u.active,
                                  })
                                }
                                className={`inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg text-xs font-semibold border disabled:opacity-40 disabled:cursor-not-allowed ${
                                  u.active
                                    ? 'border-rose-200 text-rose-700 bg-rose-50 hover:bg-rose-100'
                                    : 'border-emerald-200 text-emerald-700 bg-emerald-50 hover:bg-emerald-100'
                                }`}
                              >
                                {u.active ? (
                                  <>
                                    <UserX className="h-3.5 w-3.5" /> Deactivate
                                  </>
                                ) : (
                                  <>
                                    <UserCheck className="h-3.5 w-3.5" /> Activate
                                  </>
                                )}
                              </button>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
                <Pagination
                  page={data.page}
                  totalPages={data.totalPages}
                  totalElements={data.totalElements}
                  onPageChange={setPage}
                />
              </>
            )}
          </Card>
        </>
      ) : (
        <>
          <Card className="p-3.5 flex flex-wrap items-center justify-between gap-3">
            <p className="text-xs font-medium text-slate-600">
              Immutable audit trail of security, role, activation, and project membership changes.
            </p>
            <select
              aria-label="Filter audit action"
              value={auditActionFilter}
              onChange={(e) => {
                setAuditPage(0);
                setAuditActionFilter(e.target.value);
              }}
              className="px-3 py-1.5 text-xs border border-slate-200 rounded-lg bg-white"
            >
              <option value="">All Actions</option>
              {AUDIT_ACTIONS.map((a) => (
                <option key={a} value={a}>
                  {a.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </Card>

          <ErrorBanner message={auditError} onRetry={loadAuditLogs} />

          <Card>
            {auditLoading ? (
              <SectionLoader label="Loading security audit logs..." />
            ) : (auditData.content || []).length === 0 ? (
              <EmptyState icon={CheckCircle2} title="No audit logs found" description="Try clearing the action filter." />
            ) : (
              <>
                <div className="divide-y divide-slate-100">
                  {auditData.content.map((entry) => (
                    <div key={entry.id} className="px-5 py-3 flex flex-col sm:flex-row sm:items-center justify-between gap-2 text-xs">
                      <div className="space-y-0.5">
                        <div className="flex flex-wrap items-center gap-2">
                          <Badge value={entry.action} />
                          <span className="font-mono text-[11px] text-slate-500">{entry.entityType}</span>
                          {entry.projectKey && (
                            <span className="font-mono font-semibold text-indigo-600">{entry.projectKey}</span>
                          )}
                        </div>
                        <p className="text-slate-700">{entry.description}</p>
                        {entry.username && <p className="text-[11px] text-slate-400">Actor: @{entry.username}</p>}
                      </div>
                      <span className="text-[11px] text-slate-400 shrink-0">{formatRelativeTime(entry.createdAt)}</span>
                    </div>
                  ))}
                </div>
                <Pagination
                  page={auditData.page}
                  totalPages={auditData.totalPages}
                  totalElements={auditData.totalElements}
                  onPageChange={setAuditPage}
                />
              </>
            )}
          </Card>
        </>
      )}

      {/* Confirmation Dialog for Role / Activation Updates */}
      <Modal
        open={Boolean(pendingAction)}
        onClose={() => setPendingAction(null)}
        title={pendingAction?.type === 'ROLE' ? 'Confirm Role Change' : 'Confirm Account Status Change'}
        subtitle={pendingAction?.user ? `${pendingAction.user.fullName} (@${pendingAction.user.username})` : ''}
      >
        <div className="space-y-4">
          <div className="flex items-start gap-3 rounded-lg bg-amber-50 border border-amber-200 p-3 text-xs text-amber-900">
            <ShieldAlert className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
            {pendingAction?.type === 'ROLE' ? (
              <p>
                Update global platform role for <strong>{pendingAction.user.fullName}</strong> to{' '}
                <strong>{pendingAction.nextRole.replace(/_/g, ' ')}</strong>? This change is logged to the audit trail.
              </p>
            ) : (
              <p>
                {pendingAction?.nextActive ? 'Activate' : 'Deactivate'} user account{' '}
                <strong>{pendingAction?.user?.fullName}</strong>?{' '}
                {!pendingAction?.nextActive && 'Deactivated users immediately lose API and login access.'}
              </p>
            )}
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setPendingAction(null)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="button"
              disabled={submitting}
              onClick={handleConfirmAction}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {submitting ? 'Applying...' : 'Confirm'}
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
