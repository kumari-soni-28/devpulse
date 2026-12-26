import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertCircle,
  ExternalLink,
  GitBranch,
  GitFork,
  Github,
  Globe,
  Lock,
  Pencil,
  Plus,
  RefreshCw,
  Search,
  Star,
  Trash2,
} from 'lucide-react';
import { githubApi, projectApi, repositoryApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatCountdown, formatDateTime, formatRelativeTime } from '../utils/formatters';

const FULL_NAME_REGEX = /^[a-zA-Z0-9][a-zA-Z0-9._-]*\/[a-zA-Z0-9][a-zA-Z0-9._-]*$/;
const HTTP_URL_REGEX = /^https?:\/\/.+/i;

const INITIAL_CONNECT_FORM = (defaultProjectId = '') => ({
  projectId: defaultProjectId,
  name: '',
  fullName: '',
  repoUrl: '',
  defaultBranch: 'main',
  primaryLanguage: '',
  description: '',
});

export default function RepositoriesPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canManage = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [projects, setProjects] = useState([]);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [projectFilter, setProjectFilter] = useState('');
  const [syncFilter, setSyncFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [syncingId, setSyncingId] = useState(null);
  const [error, setError] = useState('');

  // Unified Connect Repository modal state
  const [connectModal, setConnectModal] = useState(false);
  const [form, setForm] = useState(INITIAL_CONNECT_FORM(''));
  const [pickedIsPrivate, setPickedIsPrivate] = useState(null);
  const [syncImmediately, setSyncImmediately] = useState(false);
  const [formError, setFormError] = useState('');
  const [nameManuallyEdited, setNameManuallyEdited] = useState(false);
  const [saving, setSaving] = useState(false);

  // Integrated GitHub repository picker state inside Connect modal
  const [remoteSearch, setRemoteSearch] = useState('');
  const [remoteRepos, setRemoteRepos] = useState([]);
  const [remoteRateLimit, setRemoteRateLimit] = useState(null);
  const [remoteLoading, setRemoteLoading] = useState(false);
  const [remoteError, setRemoteError] = useState('');

  // Edit repository modal state
  const [editRepo, setEditRepo] = useState(null);
  const [editForm, setEditForm] = useState({
    name: '',
    repoUrl: '',
    defaultBranch: 'main',
    primaryLanguage: '',
    description: '',
    autoSyncEnabled: true,
  });
  const [editSaving, setEditSaving] = useState(false);

  const loadRepositories = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [repoRes, projRes] = await Promise.all([
        repositoryApi.list({
          page,
          size: 10,
          projectId: projectFilter || undefined,
          syncStatus: syncFilter || undefined,
          search: search || undefined,
        }),
        projectApi.list({ page: 0, size: 50 }),
      ]);
      setData(repoRes);
      const projList = projRes.content || [];
      setProjects(projList);
      if (projList.length > 0) {
        setForm((f) => (f.projectId ? f : { ...f, projectId: String(projList[0].id) }));
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load repositories'));
    } finally {
      setLoading(false);
    }
  }, [page, projectFilter, syncFilter, search]);

  useEffect(() => {
    loadRepositories();
  }, [loadRepositories]);

  const loadRemoteRepositories = useCallback(async () => {
    if (!githubApi?.listRemoteRepos) return;
    setRemoteLoading(true);
    setRemoteError('');
    try {
      const res = await githubApi.listRemoteRepos({ page: 1, perPage: 30 });
      if (!res) {
        setRemoteRepos([]);
        setRemoteRateLimit(null);
        return;
      }
      setRemoteRepos(res.items || []);
      setRemoteRateLimit(res.rateLimit || null);
    } catch (err) {
      setRemoteRepos([]);
      setRemoteRateLimit(null);
      setRemoteError(getErrorMessage(err, 'Unable to load GitHub repositories. You can still enter owner/repo manually below.'));
    } finally {
      setRemoteLoading(false);
    }
  }, []);

  const filteredRemoteRepos = useMemo(() => {
    const q = remoteSearch.trim().toLowerCase();
    if (!q) return remoteRepos;
    return remoteRepos.filter(
      (item) =>
        item.fullName?.toLowerCase().includes(q) ||
        item.description?.toLowerCase().includes(q) ||
        item.primaryLanguage?.toLowerCase().includes(q)
    );
  }, [remoteRepos, remoteSearch]);

  const openConnectModal = () => {
    setNameManuallyEdited(false);
    setFormError('');
    setPickedIsPrivate(null);
    setSyncImmediately(false);
    setRemoteSearch('');
    setForm((prev) => ({
      ...INITIAL_CONNECT_FORM(prev.projectId || (projects[0]?.id ? String(projects[0].id) : '')),
    }));
    setConnectModal(true);
    loadRemoteRepositories();
  };

  const handleSelectRemoteRepo = (item) => {
    const fullName = item.fullName || '';
    const repoName = item.name || (fullName.includes('/') ? fullName.slice(fullName.indexOf('/') + 1) : fullName);
    setNameManuallyEdited(false);
    setFormError('');
    setPickedIsPrivate(Boolean(item.isPrivate ?? item.private));
    setForm((prev) => ({
      ...prev,
      fullName,
      name: repoName,
      repoUrl: item.htmlUrl || `https://github.com/${fullName}`,
      defaultBranch: item.defaultBranch || 'main',
      primaryLanguage: item.primaryLanguage || '',
      description: item.description || '',
    }));
  };

  const handleManualConnect = async (e) => {
    e.preventDefault();
    const trimmedFullName = form.fullName.trim();
    const trimmedName = form.name.trim();
    const trimmedUrl = form.repoUrl.trim();

    if (!form.projectId) {
      setFormError('Please select a DevPulse project.');
      return;
    }
    if (!FULL_NAME_REGEX.test(trimmedFullName)) {
      setFormError('Full name must follow owner/repository format (e.g. kumari-soni-28/devpulse), not just a username.');
      return;
    }
    if (!HTTP_URL_REGEX.test(trimmedUrl)) {
      setFormError('Repository URL must start with http:// or https://.');
      return;
    }

    setFormError('');
    setSaving(true);
    try {
      const payload = {
        ...form,
        projectId: Number(form.projectId),
        name: trimmedName,
        fullName: trimmedFullName,
        repoUrl: trimmedUrl,
        defaultBranch: form.defaultBranch.trim() || 'main',
        primaryLanguage: form.primaryLanguage.trim(),
        description: form.description.trim(),
        provider: 'GITHUB',
        ...(typeof pickedIsPrivate === 'boolean' ? { isPrivate: pickedIsPrivate } : {}),
      };
      const created = await repositoryApi.create(payload);

      if (syncImmediately && created?.id) {
        try {
          await repositoryApi.sync(created.id);
          toast.success(`Connected & synchronized ${trimmedFullName}`);
        } catch (syncErr) {
          toast.error(
            `Connected ${trimmedFullName}, but initial sync failed: ${getErrorMessage(syncErr, 'Sync failed')}`
          );
        }
      } else {
        toast.success('Repository connected');
      }

      setConnectModal(false);
      setNameManuallyEdited(false);
      setPickedIsPrivate(null);
      setSyncImmediately(false);
      setForm(INITIAL_CONNECT_FORM(projects[0]?.id ? String(projects[0].id) : ''));
      loadRepositories();
    } catch (err) {
      const msg = getErrorMessage(err, 'Failed to connect repository');
      setFormError(msg);
      toast.error(msg);
    } finally {
      setSaving(false);
    }
  };

  const openEditModal = (repo) => {
    setEditRepo(repo);
    setEditForm({
      name: repo.name || '',
      repoUrl: repo.repoUrl || '',
      defaultBranch: repo.defaultBranch || 'main',
      primaryLanguage: repo.primaryLanguage || '',
      description: repo.description || '',
      autoSyncEnabled: repo.autoSyncEnabled ?? true,
    });
  };

  const handleEditSave = async (e) => {
    e.preventDefault();
    if (!editRepo) return;
    if (!HTTP_URL_REGEX.test(editForm.repoUrl.trim())) {
      toast.error('Repository URL must start with http:// or https://.');
      return;
    }
    setEditSaving(true);
    try {
      await repositoryApi.update(editRepo.id, {
        name: editForm.name.trim(),
        repoUrl: editForm.repoUrl.trim(),
        defaultBranch: editForm.defaultBranch.trim() || 'main',
        primaryLanguage: editForm.primaryLanguage.trim(),
        description: editForm.description.trim(),
        autoSyncEnabled: Boolean(editForm.autoSyncEnabled),
      });
      toast.success(`Updated ${editRepo.fullName}`);
      setEditRepo(null);
      loadRepositories();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update repository'));
    } finally {
      setEditSaving(false);
    }
  };

  const handleSync = async (repo) => {
    setSyncingId(repo.id);
    try {
      await repositoryApi.sync(repo.id);
      toast.success(`Synchronized ${repo.fullName}`);
      loadRepositories();
    } catch (err) {
      toast.error(getErrorMessage(err, `Sync failed for ${repo.fullName}`));
      loadRepositories();
    } finally {
      setSyncingId(null);
    }
  };

  const handleDelete = async (repo) => {
    if (!window.confirm(`Remove repository "${repo.fullName}"?`)) return;
    try {
      await repositoryApi.remove(repo.id);
      toast.success('Repository removed');
      loadRepositories();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to remove repository'));
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Repositories</h2>
          <p className="text-xs text-slate-500">Connect GitHub repositories, inspect code metrics, and trigger syncs.</p>
        </div>
        {canManage && (
          <button
            type="button"
            onClick={openConnectModal}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
          >
            <Plus className="h-4 w-4" />
            Connect Repository
          </button>
        )}
      </div>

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
            placeholder="Search repositories..."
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
          value={syncFilter}
          onChange={(e) => {
            setPage(0);
            setSyncFilter(e.target.value);
          }}
          className="px-3 py-1.5 text-sm border border-slate-200 rounded-lg bg-white"
        >
          <option value="">All Sync Statuses</option>
          <option value="SYNCED">SYNCED</option>
          <option value="PENDING">PENDING</option>
          <option value="SYNCING">SYNCING</option>
          <option value="FAILED">FAILED</option>
        </select>
      </Card>

      <ErrorBanner message={error} onRetry={loadRepositories} />

      <Card>
        {loading ? (
          <SectionLoader label="Loading connected repositories..." />
        ) : data.content.length === 0 ? (
          <EmptyState
            icon={GitBranch}
            title="No repositories connected"
            description="Connect a GitHub repository by selecting from your GitHub account or entering owner/repo full name."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-5 py-3">Repository</th>
                    <th className="px-5 py-3">Project</th>
                    <th className="px-5 py-3">Language</th>
                    <th className="px-5 py-3">Stats</th>
                    <th className="px-5 py-3">Sync Status</th>
                    <th className="px-5 py-3">Last Synced</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {data.content.map((repo) => {
                    const nowMs = Date.now();
                    const isRowSyncing = syncingId === repo.id || repo.syncStatus === 'SYNCING';
                    const isRowCooldown = Boolean(repo.nextRetryAt && new Date(repo.nextRetryAt).getTime() > nowMs);
                    return (
                      <tr key={repo.id} className="hover:bg-slate-50/80">
                        <td className="px-5 py-3.5">
                          <div className="flex flex-wrap items-center gap-2">
                            <Link to={`/repositories/${repo.id}`} className="font-semibold text-slate-900 hover:text-indigo-600">
                              {repo.fullName}
                            </Link>
                            <span
                              className={`inline-flex items-center gap-1 px-1.5 py-0.5 rounded text-[10px] font-semibold ${repo.isPrivate ? 'bg-amber-50 text-amber-700' : 'bg-slate-100 text-slate-600'
                                }`}
                            >
                              {repo.isPrivate ? <Lock className="h-2.5 w-2.5" /> : <Globe className="h-2.5 w-2.5" />}
                              {repo.isPrivate ? 'Private' : 'Public'}
                            </span>
                            {repo.repoUrl && (
                              <a
                                href={repo.repoUrl}
                                target="_blank"
                                rel="noreferrer"
                                title="Open on GitHub"
                                className="text-slate-400 hover:text-indigo-600"
                              >
                                <ExternalLink className="h-3 w-3" />
                              </a>
                            )}
                          </div>
                          {repo.description && <p className="text-xs text-slate-500 line-clamp-1 mt-0.5">{repo.description}</p>}
                          <p className="text-[11px] text-slate-400 mt-0.5">
                            Default: <code className="font-mono text-slate-600">{repo.defaultBranch || 'main'}</code>
                            {repo.branchesCount > 0 && ` · ${repo.branchesCount} branches`}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 font-mono text-xs text-indigo-600">{repo.projectKey}</td>
                        <td className="px-5 py-3.5 text-xs text-slate-600">{repo.primaryLanguage || '—'}</td>
                        <td className="px-5 py-3.5 text-xs text-slate-600 tabular-nums">
                          <span className="inline-flex items-center gap-1 mr-2.5">
                            <Star className="h-3.5 w-3.5 text-amber-500" /> {repo.starsCount}
                          </span>
                          <span className="inline-flex items-center gap-1">
                            <GitFork className="h-3.5 w-3.5 text-slate-400" /> {repo.forksCount}
                          </span>
                        </td>
                        <td className="px-5 py-3.5">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <Badge value={repo.syncStatus} />
                            <span className="text-[10px] font-medium text-slate-400">
                              {repo.autoSyncEnabled === false ? 'Manual' : 'Auto'}
                            </span>
                          </div>
                          {repo.syncStatus === 'SYNCING' && repo.syncProgress && (
                            <p className="text-[11px] text-indigo-600 mt-1">{repo.syncProgress}</p>
                          )}
                          {repo.syncStatus === 'FAILED' && repo.syncError && (
                            <p className="text-[11px] text-rose-600 mt-1 max-w-xs line-clamp-2" title={repo.syncError}>
                              {repo.syncError}
                            </p>
                          )}
                          {repo.rateLimitRemaining != null && repo.rateLimitLimit != null && (
                            <p className="text-[10px] text-slate-500 mt-0.5">
                              API Quota: {repo.rateLimitRemaining}/{repo.rateLimitLimit}
                            </p>
                          )}
                          {isRowCooldown && (
                            <p className="text-[10px] text-amber-700 mt-0.5">
                              Retry {formatCountdown(repo.nextRetryAt, nowMs)} ({formatDateTime(repo.nextRetryAt)})
                            </p>
                          )}
                        </td>
                        <td className="px-5 py-3.5 text-xs text-slate-500">{formatRelativeTime(repo.lastSyncedAt)}</td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="inline-flex items-center gap-1.5">
                            <button
                              type="button"
                              disabled={isRowSyncing || isRowCooldown}
                              title={isRowCooldown ? `Eligible ${formatDateTime(repo.nextRetryAt)}` : undefined}
                              onClick={() => handleSync(repo)}
                              className={`inline-flex items-center gap-1 px-2.5 py-1 rounded-md border text-xs font-medium disabled:opacity-50 ${repo.syncStatus === 'FAILED'
                                  ? 'border-rose-200 text-rose-700 bg-rose-50 hover:bg-rose-100'
                                  : 'border-slate-200 text-slate-700 hover:bg-slate-100'
                                }`}
                            >
                              <RefreshCw className={`h-3 w-3 ${isRowSyncing ? 'animate-spin' : ''}`} />
                              {isRowSyncing
                                ? 'Syncing'
                                : isRowCooldown
                                  ? 'Cooldown'
                                  : repo.syncStatus === 'FAILED'
                                    ? 'Retry'
                                    : 'Sync'}
                            </button>
                            <Link
                              to={`/repositories/${repo.id}`}
                              className="px-2.5 py-1 rounded-md text-xs font-medium text-indigo-600 hover:bg-indigo-50"
                            >
                              Details
                            </Link>
                            {canManage && (
                              <>
                                <button
                                  type="button"
                                  aria-label={`Edit ${repo.fullName}`}
                                  onClick={() => openEditModal(repo)}
                                  className="p-1.5 text-slate-400 hover:text-indigo-600 rounded-md hover:bg-indigo-50"
                                >
                                  <Pencil className="h-3.5 w-3.5" />
                                </button>
                                <button
                                  type="button"
                                  aria-label={`Remove ${repo.fullName}`}
                                  onClick={() => handleDelete(repo)}
                                  className="p-1.5 text-slate-400 hover:text-rose-600 rounded-md hover:bg-rose-50"
                                >
                                  <Trash2 className="h-3.5 w-3.5" />
                                </button>
                              </>
                            )}
                          </div>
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

      {/* Unified Connect Repository Modal (GitHub Picker + Manual Entry) */}
      <Modal
        open={connectModal}
        onClose={() => setConnectModal(false)}
        title="Connect GitHub Repository"
        subtitle="Select a repository from your linked GitHub account or enter owner/repo manually."
        maxWidth="max-w-2xl"
      >
        <form onSubmit={handleManualConnect} className="space-y-4">
          {/* Embedded GitHub Repository Picker */}
          <div className="rounded-xl border border-slate-200 bg-slate-50/70 p-3 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Github className="h-4 w-4 text-slate-700" />
                <span className="text-xs font-semibold text-slate-800">Pick from Connected GitHub Account</span>
                {remoteRateLimit?.remaining != null && (
                  <span className="text-[11px] text-slate-400">
                    API quota: {remoteRateLimit.remaining}/{remoteRateLimit.limit}
                  </span>
                )}
              </div>
              <button
                type="button"
                onClick={loadRemoteRepositories}
                disabled={remoteLoading}
                className="inline-flex items-center gap-1 text-xs font-medium text-indigo-600 hover:text-indigo-700 disabled:opacity-50"
              >
                <RefreshCw className={`h-3 w-3 ${remoteLoading ? 'animate-spin' : ''}`} />
                Refresh GitHub List
              </button>
            </div>

            {remoteRepos.length > 0 && (
              <div className="relative">
                <Search className="h-3.5 w-3.5 text-slate-400 absolute left-2.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={remoteSearch}
                  onChange={(e) => setRemoteSearch(e.target.value)}
                  placeholder="Filter your GitHub repositories by name, language, or description..."
                  className="w-full pl-8 pr-3 py-1.5 text-xs border border-slate-200 rounded-lg bg-white"
                />
              </div>
            )}

            {remoteLoading ? (
              <p className="text-xs text-slate-500 py-2">Loading your GitHub repositories...</p>
            ) : remoteError ? (
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-amber-50 border border-amber-200 px-3 py-2 text-xs text-amber-800">
                <span>{remoteError}</span>
                <Link to="/settings" className="font-semibold underline hover:text-amber-900">
                  Manage GitHub OAuth
                </Link>
              </div>
            ) : filteredRemoteRepos.length === 0 ? (
              <p className="text-xs text-slate-500">
                {remoteRepos.length === 0
                  ? 'No remote repositories loaded. Link GitHub in Settings or enter owner/repo below.'
                  : 'No GitHub repositories match your filter.'}
              </p>
            ) : (
              <div className="max-h-44 overflow-y-auto divide-y divide-slate-200/80 rounded-lg border border-slate-200 bg-white">
                {filteredRemoteRepos.map((item) => {
                  const isPrivate = Boolean(item.isPrivate ?? item.private);
                  const isSelected = form.fullName.trim().toLowerCase() === item.fullName?.toLowerCase();
                  return (
                    <div
                      key={item.githubId || item.fullName}
                      className={`px-3 py-2 flex items-center justify-between gap-3 ${isSelected ? 'bg-indigo-50/70' : 'hover:bg-slate-50'
                        }`}
                    >
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="text-xs font-semibold text-slate-900 truncate">{item.fullName}</span>
                          <span
                            className={`px-1.5 py-0.5 rounded text-[10px] font-semibold ${isPrivate ? 'bg-amber-50 text-amber-700' : 'bg-slate-100 text-slate-600'
                              }`}
                          >
                            {isPrivate ? 'Private' : 'Public'}
                          </span>
                          {item.primaryLanguage && (
                            <span className="text-[10px] text-indigo-600 font-medium">{item.primaryLanguage}</span>
                          )}
                          {item.alreadyImported && (
                            <span className="text-[10px] text-emerald-700 font-semibold">Already Connected</span>
                          )}
                        </div>
                        {item.description && (
                          <p className="text-[11px] text-slate-500 truncate mt-0.5">{item.description}</p>
                        )}
                      </div>
                      <button
                        type="button"
                        disabled={item.alreadyImported}
                        onClick={() => handleSelectRemoteRepo(item)}
                        className="px-2.5 py-1 rounded-md text-xs font-semibold border border-indigo-200 text-indigo-700 bg-indigo-50 hover:bg-indigo-100 disabled:opacity-40 disabled:cursor-not-allowed shrink-0"
                      >
                        {isSelected ? 'Selected' : 'Select'}
                      </button>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {formError && (
            <div className="flex items-start gap-2 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">
              <AlertCircle className="h-4 w-4 shrink-0 mt-0.5" />
              <span>{formError}</span>
            </div>
          )}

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
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Full Name (owner/repo) *</label>
              <input
                type="text"
                value={form.fullName}
                onChange={(e) => {
                  const fn = e.target.value;
                  const slashIdx = fn.indexOf('/');
                  const derivedName = slashIdx >= 0 ? fn.slice(slashIdx + 1) : fn;
                  setFormError('');
                  setForm((prev) => ({
                    ...prev,
                    fullName: fn,
                    name: nameManuallyEdited ? prev.name : derivedName,
                    repoUrl: slashIdx >= 0 && fn.slice(slashIdx + 1) ? `https://github.com/${fn.trim()}` : prev.repoUrl,
                  }));
                }}
                placeholder="spring-projects/spring-petclinic"
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Display Name *</label>
              <input
                type="text"
                value={form.name}
                onChange={(e) => {
                  const nextName = e.target.value;
                  setNameManuallyEdited(Boolean(nextName.trim()));
                  setForm((prev) => ({ ...prev, name: nextName }));
                }}
                placeholder="spring-petclinic"
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Repository URL *</label>
            <input
              type="url"
              value={form.repoUrl}
              onChange={(e) => setForm({ ...form, repoUrl: e.target.value })}
              placeholder="https://github.com/spring-projects/spring-petclinic"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Default Branch</label>
              <input
                type="text"
                value={form.defaultBranch}
                onChange={(e) => setForm({ ...form, defaultBranch: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Language</label>
              <input
                type="text"
                value={form.primaryLanguage}
                onChange={(e) => setForm({ ...form, primaryLanguage: e.target.value })}
                placeholder="Java"
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
          </div>

          <label className="flex items-center gap-2 text-xs text-slate-700 pt-1">
            <input
              type="checkbox"
              checked={syncImmediately}
              onChange={(e) => setSyncImmediately(e.target.checked)}
              className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
            />
            Synchronize commits, branches, PRs, and issues immediately after connecting
          </label>

          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setConnectModal(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={saving}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {saving ? 'Connecting...' : 'Connect'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Edit Repository Modal */}
      <Modal
        open={Boolean(editRepo)}
        onClose={() => setEditRepo(null)}
        title="Edit Repository Settings"
        subtitle={editRepo?.fullName}
      >
        <form onSubmit={handleEditSave} className="space-y-3.5">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Display Name *</label>
            <input
              type="text"
              value={editForm.name}
              onChange={(e) => setEditForm({ ...editForm, name: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Repository URL *</label>
            <input
              type="url"
              value={editForm.repoUrl}
              onChange={(e) => setEditForm({ ...editForm, repoUrl: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Default Branch</label>
              <input
                type="text"
                value={editForm.defaultBranch}
                onChange={(e) => setEditForm({ ...editForm, defaultBranch: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Language</label>
              <input
                type="text"
                value={editForm.primaryLanguage}
                onChange={(e) => setEditForm({ ...editForm, primaryLanguage: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Description</label>
            <textarea
              rows={2}
              value={editForm.description}
              onChange={(e) => setEditForm({ ...editForm, description: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>
          <label className="flex items-center gap-2 text-xs text-slate-700">
            <input
              type="checkbox"
              checked={editForm.autoSyncEnabled}
              onChange={(e) => setEditForm({ ...editForm, autoSyncEnabled: e.target.checked })}
              className="rounded border-slate-300 text-indigo-600 focus:ring-indigo-500"
            />
            Enable automatic scheduled synchronization
          </label>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setEditRepo(null)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={editSaving}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {editSaving ? 'Saving...' : 'Save Changes'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
