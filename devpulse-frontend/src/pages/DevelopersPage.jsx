import { useCallback, useEffect, useState } from 'react';
import { Github, Search, Shield, Users } from 'lucide-react';
import { userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';

const ALL_ROLES = ['ADMIN', 'PROJECT_MANAGER', 'DEVELOPER'];

export default function DevelopersPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const isAdmin = hasRole('ADMIN');

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [roleFilter, setRoleFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [roleModalUser, setRoleModalUser] = useState(null);
  const [selectedRoles, setSelectedRoles] = useState([]);
  const [savingRoles, setSavingRoles] = useState(false);

  const loadUsers = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await userApi.list({
        page,
        size: 12,
        search: search || undefined,
        role: roleFilter || undefined,
      });
      setData(res);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load developers'));
    } finally {
      setLoading(false);
    }
  }, [page, search, roleFilter]);

  useEffect(() => {
    loadUsers();
  }, [loadUsers]);

  const openRoleModal = (u) => {
    setRoleModalUser(u);
    setSelectedRoles(u.roles || ['DEVELOPER']);
  };

  const toggleRole = (role) => {
    setSelectedRoles((prev) =>
      prev.includes(role) ? prev.filter((r) => r !== role) : [...prev, role]
    );
  };

  const handleSaveRoles = async (e) => {
    e.preventDefault();
    if (selectedRoles.length === 0) {
      toast.error('Select at least one role');
      return;
    }
    setSavingRoles(true);
    try {
      await userApi.updateRoles(roleModalUser.id, selectedRoles);
      toast.success(`Updated roles for ${roleModalUser.fullName}`);
      setRoleModalUser(null);
      loadUsers();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update roles'));
    } finally {
      setSavingRoles(false);
    }
  };

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">Engineering Team</h2>
        <p className="text-xs text-slate-500">Directory of developers, project managers, GitHub handles, and platform roles.</p>
      </div>

      <Card className="p-3.5 flex flex-col sm:flex-row gap-3">
        <div className="relative flex-1">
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
      </Card>

      <ErrorBanner message={error} onRetry={loadUsers} />

      {loading ? (
        <SectionLoader label="Loading team members..." />
      ) : data.content.length === 0 ? (
        <Card>
          <EmptyState icon={Users} title="No team members found" />
        </Card>
      ) : (
        <>
          <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
            {data.content.map((u) => (
              <Card key={u.id} className="p-5 flex flex-col justify-between gap-4">
                <div>
                  <div className="flex items-start justify-between gap-3">
                    <div className="flex items-center gap-3 min-w-0">
                      <div className="h-10 w-10 rounded-full bg-indigo-50 text-indigo-700 font-semibold text-sm flex items-center justify-center shrink-0">
                        {(u.fullName || u.username).slice(0, 2).toUpperCase()}
                      </div>
                      <div className="min-w-0">
                        <h3 className="text-sm font-semibold text-slate-900 truncate">{u.fullName}</h3>
                        <p className="text-xs text-slate-500 truncate">@{u.username}</p>
                      </div>
                    </div>
                    {isAdmin && (
                      <button
                        type="button"
                        onClick={() => openRoleModal(u)}
                        className="p-1.5 rounded-lg text-slate-400 hover:text-indigo-600 hover:bg-indigo-50"
                        title="Manage roles"
                      >
                        <Shield className="h-4 w-4" />
                      </button>
                    )}
                  </div>

                  <p className="text-xs text-slate-600 mt-3">{u.jobTitle || 'Software Contributor'}</p>
                  <p className="text-xs text-slate-500 mt-0.5 truncate">{u.email}</p>

                  {u.githubUsername && (
                    <div className="mt-2.5 inline-flex items-center gap-1.5 text-xs text-slate-700 bg-slate-50 border border-slate-200/80 px-2 py-0.5 rounded-md">
                      <Github className="h-3.5 w-3.5" />
                      <span>@{u.githubUsername}</span>
                    </div>
                  )}
                </div>

                <div className="pt-3 border-t border-slate-100 flex flex-wrap gap-1.5">
                  {(u.roles || []).map((r) => (
                    <Badge key={r} value={r} />
                  ))}
                </div>
              </Card>
            ))}
          </div>
          <Card>
            <Pagination page={data.page} totalPages={data.totalPages} totalElements={data.totalElements} onPageChange={setPage} />
          </Card>
        </>
      )}

      <Modal
        open={Boolean(roleModalUser)}
        onClose={() => setRoleModalUser(null)}
        title={`Manage Roles — ${roleModalUser?.fullName}`}
        subtitle="Assign platform security roles."
      >
        <form onSubmit={handleSaveRoles} className="space-y-4">
          <div className="space-y-2">
            {ALL_ROLES.map((role) => (
              <label key={role} className="flex items-center gap-2.5 p-2.5 rounded-lg border border-slate-200 cursor-pointer hover:bg-slate-50">
                <input
                  type="checkbox"
                  checked={selectedRoles.includes(role)}
                  onChange={() => toggleRole(role)}
                  className="rounded border-slate-300 text-indigo-600"
                />
                <span className="text-sm font-medium text-slate-800">{role.replace(/_/g, ' ')}</span>
              </label>
            ))}
          </div>
          <div className="flex justify-end gap-2">
            <button type="button" onClick={() => setRoleModalUser(null)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={savingRoles}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {savingRoles ? 'Saving...' : 'Update Roles'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
