import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Download, ExternalLink, GitBranch, GitFork, Github, Plus, RefreshCw, Search, Star, Trash2 } from 'lucide-react';
import { githubApi, projectApi, repositoryApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader, Spinner } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatRelativeTime } from '../utils/formatters';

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

  // Manual connect modal
  const [connectModal, setConnectModal] = useState(false);
  const [form, setForm] = useState({
    projectId: '',
    name: '',
    fullName: '',
    repoUrl: '',
    defaultBranch: 'main',
    primaryLanguage: '',
    description: '',
  });
  const [nameManuallyEdited, setNameManuallyEdited] = useState(false);
  const [saving, setSaving] = useState(false);

  // GitHub import modal
  const [importModal, setImportModal] = useState(false);
  const [importProjectId, setImportProjectId] = useState('');
  const [remoteQuery, setRemoteQuery] = useState('');
  const [remotePage, setRemotePage] = useState(1);
  const [remoteData, setRemoteData] = useState({ items: [], hasNextPage: false, rateLimit: null });
  const [loadingRemote, setLoadingRemote] = useState(false);
  const [importingFullName, setImportingFullName] = useState('');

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
        setImportProjectId((pid) => pid || String(projList[0].id));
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

  const loadRemoteRepos = useCallback(async (pageNum = 1, q = remoteQuery) => {
    setLoadingRemote(true);
    try {
      const res = await githubApi.listRemoteRepos({ query: q || undefined, page: pageNum, perPage: 10 });
      setRemoteData(res);
      setRemotePage(pageNum);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to fetch GitHub repositories'));
    } finally {
      setLoadingRemote(false);
    }
  }, [remoteQuery, toast]);

  const openImportModal = () => {
    setImportModal(true);
    loadRemoteRepos(1, '');
  };

  const handleManualConnect = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      await repositoryApi.create({
        ...form,
        projectId: Number(form.projectId),
        provider: 'GITHUB',
      });
      toast.success('Repository connected');
      setConnectModal(false);
      setNameManuallyEdited(false);
      setForm({ projectId: projects[0]?.id ? String(projects[0].id) : '', name: '', fullName: '', repoUrl: '', defaultBranch: 'main', primaryLanguage: '', description: '' });
      loadRepositories();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to connect repository'));
    } finally {
      setSaving(false);
    }
  };

  const handleImportGitHubRepo = async (fullName) => {
    if (!importProjectId) {
      toast.error('Please select a target DevPulse project first');
      return;
    }
    setImportingFullName(fullName);
    try {
      const imported = await githubApi.importRepo({
        projectId: Number(importProjectId),
        fullName,
        syncImmediately: true,
      });
      if (imported?.syncStatus === 'FAILED') {
        toast.error(imported.syncError || `Imported ${fullName}, but initial synchronization failed.`);
      } else {
        toast.success(`Imported & synced ${fullName}`);
      }
    } catch (err) {
      toast.error(getErrorMessage(err, `Failed to import ${fullName}`));
    } finally {
      await Promise.allSettled([loadRemoteRepos(remotePage, remoteQuery), loadRepositories()]);
      setImportingFullName('');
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
          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={openImportModal}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 text-slate-800 text-xs font-semibold"
            >
              <Github className="h-4 w-4" />
              Import from GitHub
            </button>
            <button
              type="button"
              onClick={() => {
                setNameManuallyEdited(false);
                setConnectModal(true);
              }}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold shadow-sm"
            >
              <Plus className="h-4 w-4" />
              Connect Repository
            </button>
          </div>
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
            description="Import repositories from GitHub or connect one by owner/repo full name."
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
                  {data.content.map((repo) => (
                    <tr key={repo.id} className="hover:bg-slate-50/80">
                      <td className="px-5 py-3.5">
                        <Link to={`/repositories/${repo.id}`} className="font-semibold text-slate-900 hover:text-indigo-600">
                          {repo.fullName}
                        </Link>
                        {repo.description && <p className="text-xs text-slate-500 line-clamp-1 mt-0.5">{repo.description}</p>}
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
                        <Badge value={repo.syncStatus} />
                        {repo.syncStatus === 'FAILED' && repo.syncError && (
                          <p className="text-[11px] text-rose-600 mt-1 max-w-xs line-clamp-2" title={repo.syncError}>
                            {repo.syncError}
                          </p>
                        )}
                      </td>
                      <td className="px-5 py-3.5 text-xs text-slate-500">{formatRelativeTime(repo.lastSyncedAt)}</td>
                      <td className="px-5 py-3.5 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            disabled={syncingId === repo.id}
                            onClick={() => handleSync(repo)}
                            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md border border-slate-200 text-xs font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50"
                          >
                            <RefreshCw className={`h-3 w-3 ${syncingId === repo.id ? 'animate-spin' : ''}`} />
                            {syncingId === repo.id ? 'Syncing' : 'Sync'}
                          </button>
                          <Link
                            to={`/repositories/${repo.id}`}
                            className="px-2.5 py-1 rounded-md text-xs font-medium text-indigo-600 hover:bg-indigo-50"
                          >
                            Details
                          </Link>
                          {canManage && (
                            <button
                              type="button"
                              onClick={() => handleDelete(repo)}
                              className="p-1.5 text-slate-400 hover:text-rose-600 rounded-md hover:bg-rose-50"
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
            <Pagination
              page={data.page}
              totalPages={data.totalPages}
              totalElements={data.totalElements}
              onPageChange={setPage}
            />
          </>
        )}
      </Card>

      {/* Connect Manually Modal */}
      <Modal
        open={connectModal}
        onClose={() => setConnectModal(false)}
        title="Connect GitHub Repository"
        subtitle="Link a repository to a DevPulse project."
      >
        <form onSubmit={handleManualConnect} className="space-y-3.5">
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

      {/* Import from GitHub Modal */}
      <Modal
        open={importModal}
        onClose={() => setImportModal(false)}
        title="Import Repository from GitHub"
        subtitle="Browse your GitHub repositories or search public repositories via the backend GitHub integration."
        maxWidth="max-w-2xl"
      >
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Target DevPulse Project *</label>
              <select
                value={importProjectId}
                onChange={(e) => setImportProjectId(e.target.value)}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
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
              <label className="block text-xs font-semibold text-slate-700 mb-1">Search GitHub</label>
              <div className="flex gap-1.5">
                <input
                  type="text"
                  value={remoteQuery}
                  onChange={(e) => setRemoteQuery(e.target.value)}
                  placeholder="e.g. spring-boot or org/repo"
                  className="flex-1 px-3 py-2 text-sm border border-slate-200 rounded-lg"
                />
                <button
                  type="button"
                  onClick={() => loadRemoteRepos(1, remoteQuery)}
                  className="px-3 py-2 rounded-lg bg-slate-900 text-white text-xs font-semibold hover:bg-slate-800"
                >
                  Search
                </button>
              </div>
            </div>
          </div>

          {remoteData.rateLimit && (
            <div className="text-[11px] text-slate-500 flex items-center justify-between bg-slate-50 px-3 py-1.5 rounded-lg border border-slate-200/70">
              <span>
                GitHub API Rate Limit: <strong>{remoteData.rateLimit.remaining}</strong> / {remoteData.rateLimit.limit} remaining
              </span>
              <span>Page {remotePage}</span>
            </div>
          )}

          {loadingRemote ? (
            <SectionLoader label="Fetching repositories from GitHub..." />
          ) : (
            <div className="divide-y divide-slate-100 border border-slate-200 rounded-xl overflow-hidden">
              {remoteData.items.length === 0 ? (
                <EmptyState title="No GitHub repositories found" description="Try another search query or link GitHub OAuth in Settings." />
              ) : (
                remoteData.items.map((item) => (
                  <div key={item.githubId} className="p-3.5 flex items-center justify-between gap-3 hover:bg-slate-50">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="text-sm font-semibold text-slate-900 truncate">{item.fullName}</span>
                        {item.primaryLanguage && <Badge variant="neutral">{item.primaryLanguage}</Badge>}
                        <a href={item.htmlUrl} target="_blank" rel="noreferrer" className="text-slate-400 hover:text-slate-700">
                          <ExternalLink className="h-3.5 w-3.5" />
                        </a>
                      </div>
                      {item.description && <p className="text-xs text-slate-500 line-clamp-1 mt-0.5">{item.description}</p>}
                    </div>
                    <button
                      type="button"
                      disabled={item.alreadyImported || importingFullName === item.fullName}
                      onClick={() => handleImportGitHubRepo(item.fullName)}
                      className="shrink-0 inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold bg-indigo-600 text-white hover:bg-indigo-700 disabled:bg-slate-100 disabled:text-slate-500"
                    >
                      {importingFullName === item.fullName ? (
                        <Spinner size="sm" className="text-white" />
                      ) : (
                        <Download className="h-3.5 w-3.5" />
                      )}
                      {item.alreadyImported ? 'Imported' : importingFullName === item.fullName ? 'Importing...' : 'Import & Sync'}
                    </button>
                  </div>
                ))
              )}
            </div>
          )}

          <div className="flex items-center justify-between pt-1">
            <button
              type="button"
              disabled={remotePage <= 1 || loadingRemote}
              onClick={() => loadRemoteRepos(remotePage - 1, remoteQuery)}
              className="px-3 py-1.5 rounded-lg border border-slate-200 text-xs font-medium disabled:opacity-40"
            >
              Previous Page
            </button>
            <button
              type="button"
              disabled={!remoteData.hasNextPage || loadingRemote}
              onClick={() => loadRemoteRepos(remotePage + 1, remoteQuery)}
              className="px-3 py-1.5 rounded-lg border border-slate-200 text-xs font-medium disabled:opacity-40"
            >
              Next Page
            </button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
