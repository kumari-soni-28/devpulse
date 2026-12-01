import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { FolderGit2, Pencil, Plus, Search, Trash2 } from 'lucide-react';
import { projectApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatDate } from '../utils/formatters';

const STATUSES = ['PLANNING', 'ACTIVE', 'ON_HOLD', 'COMPLETED', 'ARCHIVED'];

const EMPTY_FORM = {
  name: '',
  projectKey: '',
  description: '',
  status: 'ACTIVE',
  startDate: '',
  targetEndDate: '',
};

export default function ProjectsPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [modalOpen, setModalOpen] = useState(false);
  const [editingId, setEditingId] = useState(null);
  const [form, setForm] = useState(EMPTY_FORM);
  const [saving, setSaving] = useState(false);

  const loadProjects = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const res = await projectApi.list({
        page,
        size: 10,
        search: search || undefined,
        status: statusFilter || undefined,
      });
      setData(res);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to fetch projects'));
    } finally {
      setLoading(false);
    }
  }, [page, search, statusFilter]);

  useEffect(() => {
    loadProjects();
  }, [loadProjects]);

  const openCreateModal = () => {
    setEditingId(null);
    setForm(EMPTY_FORM);
    setModalOpen(true);
  };

  const openEditModal = (project) => {
    setEditingId(project.id);
    setForm({
      name: project.name,
      projectKey: project.projectKey,
      description: project.description || '',
      status: project.status,
      startDate: project.startDate || '',
      targetEndDate: project.targetEndDate || '',
    });
    setModalOpen(true);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      const payload = {
        ...form,
        projectKey: form.projectKey.toUpperCase().trim(),
        startDate: form.startDate || null,
        targetEndDate: form.targetEndDate || null,
      };
      if (editingId) {
        await projectApi.update(editingId, payload);
        toast.success('Project updated');
      } else {
        await projectApi.create(payload);
        toast.success('Project created');
      }
      setModalOpen(false);
      loadProjects();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to save project'));
    } finally {
      setSaving(false);
    }
  };

  const handleDelete = async (project) => {
    if (!window.confirm(`Delete project "${project.name}" (${project.projectKey})?`)) return;
    try {
      await projectApi.remove(project.id);
      toast.success('Project deleted');
      loadProjects();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to delete project'));
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Projects</h2>
          <p className="text-xs text-slate-500">Manage software initiatives, team memberships, and connected repos.</p>
        </div>
        {canManage && (
          <button
            type="button"
            onClick={openCreateModal}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
          >
            <Plus className="h-4 w-4" />
            New Project
          </button>
        )}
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
            placeholder="Search projects by name, key, or description..."
            className="w-full pl-9 pr-3 py-1.5 text-sm border border-slate-200 rounded-lg focus:outline-none focus:ring-2 focus:ring-indigo-500/20"
          />
        </div>
        <select
          value={statusFilter}
          onChange={(e) => {
            setPage(0);
            setStatusFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white text-slate-700"
        >
          <option value="">All Statuses</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, ' ')}
            </option>
          ))}
        </select>
      </Card>

      <ErrorBanner message={error} onRetry={loadProjects} />

      <Card>
        {loading ? (
          <SectionLoader label="Loading projects..." />
        ) : data.content.length === 0 ? (
          <EmptyState
            icon={FolderGit2}
            title="No projects found"
            description={
              canManage
                ? 'Create your first project to organize repositories, issues, and tasks.'
                : 'No projects match your filters.'
            }
            action={
              canManage && (
                <button
                  type="button"
                  onClick={openCreateModal}
                  className="px-3.5 py-2 rounded-lg bg-indigo-600 text-white text-xs font-semibold"
                >
                  Create Project
                </button>
              )
            }
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-5 py-3">Key</th>
                    <th className="px-5 py-3">Project</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3">Owner</th>
                    <th className="px-5 py-3">Members / Repos</th>
                    <th className="px-5 py-3">Target End</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {data.content.map((p) => (
                    <tr key={p.id} className="hover:bg-slate-50/80 transition-colors">
                      <td className="px-5 py-3.5 font-mono text-xs font-semibold text-indigo-600">{p.projectKey}</td>
                      <td className="px-5 py-3.5">
                        <Link to={`/projects/${p.id}`} className="font-semibold text-slate-900 hover:text-indigo-600">
                          {p.name}
                        </Link>
                        {p.description && <p className="text-xs text-slate-500 line-clamp-1 mt-0.5">{p.description}</p>}
                      </td>
                      <td className="px-5 py-3.5">
                        <Badge value={p.status} />
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-600">{p.ownerFullName}</td>
                      <td className="px-5 py-3.5 text-xs text-slate-600 tabular-nums">
                        {p.memberCount} members · {p.repositoryCount} repos
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-600">{formatDate(p.targetEndDate)}</td>
                      <td className="px-5 py-3.5 text-right">
                        <div className="inline-flex items-center gap-1">
                          <Link
                            to={`/projects/${p.id}`}
                            className="px-2.5 py-1 text-xs font-medium text-indigo-600 hover:bg-indigo-50 rounded-md"
                          >
                            Open
                          </Link>
                          {canManage && (
                            <>
                              <button
                                type="button"
                                onClick={() => openEditModal(p)}
                                className="p-1.5 text-slate-400 hover:text-slate-700 rounded-md hover:bg-slate-100"
                                title="Edit project"
                              >
                                <Pencil className="h-3.5 w-3.5" />
                              </button>
                              <button
                                type="button"
                                onClick={() => handleDelete(p)}
                                className="p-1.5 text-slate-400 hover:text-rose-600 rounded-md hover:bg-rose-50"
                                title="Delete project"
                              >
                                <Trash2 className="h-3.5 w-3.5" />
                              </button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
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

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editingId ? 'Edit Project' : 'Create New Project'}
        subtitle="Configure project identity, status, and target milestones."
      >
        <form onSubmit={handleSubmit} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="sm:col-span-2">
              <label className="block text-xs font-semibold text-slate-700 mb-1">Project Name *</label>
              <input
                type="text"
                value={form.name}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="DevPulse Core"
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Key *</label>
              <input
                type="text"
                value={form.projectKey}
                onChange={(e) => setForm({ ...form, projectKey: e.target.value.toUpperCase() })}
                placeholder="DPC"
                className="w-full px-3 py-2 text-sm font-mono uppercase border border-slate-200 rounded-lg"
                required
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Description</label>
            <textarea
              rows={3}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Scope and engineering objectives..."
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Status</label>
              <select
                value={form.status}
                onChange={(e) => setForm({ ...form, status: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              >
                {STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {s.replace(/_/g, ' ')}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Start Date</label>
              <input
                type="date"
                value={form.startDate}
                onChange={(e) => setForm({ ...form, startDate: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Target End</label>
              <input
                type="date"
                value={form.targetEndDate}
                onChange={(e) => setForm({ ...form, targetEndDate: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
          </div>

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={() => setModalOpen(false)}
              className="px-4 py-2 text-xs font-semibold text-slate-600 hover:bg-slate-100 rounded-lg"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {saving ? 'Saving...' : editingId ? 'Save Changes' : 'Create Project'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
