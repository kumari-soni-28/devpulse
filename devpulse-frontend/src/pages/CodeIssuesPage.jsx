import { useCallback, useEffect, useState } from 'react';
import { Bug, FileCode2, History, Search, UserPlus } from 'lucide-react';
import { projectApi, qualityApi, repositoryApi, teamApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, EmptyState, ErrorBanner } from '../components/common/Card';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { SectionLoader } from '../components/common/Spinner';
import { formatDateTime } from '../utils/formatters';

const CATEGORIES = ['BUG', 'VULNERABILITY', 'CODE_SMELL', 'SECURITY_HOTSPOT', 'DEPENDENCY', 'STYLE', 'DUPLICATION'];
const SEVERITIES = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW', 'INFORMATIONAL'];
const STATUSES = ['OPEN', 'IN_PROGRESS', 'RESOLVED', 'FALSE_POSITIVE', 'ACCEPTED_RISK'];
const SOURCES = ['SONARQUBE', 'SONARCLOUD', 'CHECKSTYLE', 'PMD', 'SPOTBUGS', 'ESLINT', 'OWASP_DEPENDENCY_CHECK', 'CPD'];

export default function CodeIssuesPage() {
  const { user } = useAuth();
  const toast = useToast();

  const [projects, setProjects] = useState([]);
  const [repositories, setRepositories] = useState([]);
  const [teamMembers, setTeamMembers] = useState([]);

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState('');
  const [projectId, setProjectId] = useState('');
  const [repositoryId, setRepositoryId] = useState('');
  const [severity, setSeverity] = useState('');
  const [category, setCategory] = useState('');
  const [status, setStatus] = useState('');
  const [source, setSource] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [detailModal, setDetailModal] = useState(null);
  const [loadingDetail, setLoadingDetail] = useState(false);

  const [assignTarget, setAssignTarget] = useState(null);
  const [selectedAssigneeId, setSelectedAssigneeId] = useState('');
  const [statusTarget, setStatusTarget] = useState(null);
  const [nextStatus, setNextStatus] = useState('IN_PROGRESS');
  const [resolutionNotes, setResolutionNotes] = useState('');
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    Promise.all([
      projectApi.list({ size: 50 }).catch(() => ({ content: [] })),
      repositoryApi.list({ size: 100 }).catch(() => ({ content: [] })),
      teamApi.listMembers({ size: 100 }).catch(() => ({ content: [] })),
    ]).then(([projRes, repoRes, teamRes]) => {
      setProjects(projRes.content || []);
      setRepositories(repoRes.content || []);
      setTeamMembers((teamRes.content || []).filter((m) => m.active));
    });
  }, []);

  const loadIssues = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const params = { page, size: 15 };
      if (search.trim()) params.search = search.trim();
      if (projectId) params.projectId = projectId;
      if (repositoryId) params.repositoryId = repositoryId;
      if (severity) params.severity = severity;
      if (category) params.category = category;
      if (status) params.status = status;
      if (source) params.detectionSource = source;
      setData(await qualityApi.getIssues(params));
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load code issues'));
    } finally {
      setLoading(false);
    }
  }, [page, search, projectId, repositoryId, severity, category, status, source]);

  useEffect(() => {
    loadIssues();
  }, [loadIssues]);

  const openDetailModal = async (issue) => {
    setDetailModal({ issue, resolutionHistory: [] });
    setLoadingDetail(true);
    try {
      const res = await qualityApi.getIssueDetails(issue.id);
      setDetailModal(res);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to load issue details'));
    } finally {
      setLoadingDetail(false);
    }
  };

  const handleAssignSubmit = async (e) => {
    e.preventDefault();
    if (!assignTarget) return;
    setSaving(true);
    try {
      await qualityApi.assignIssue(assignTarget.id, selectedAssigneeId ? Number(selectedAssigneeId) : null);
      toast.success('Updated code issue assignment');
      setAssignTarget(null);
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to assign code issue'));
    } finally {
      setSaving(false);
    }
  };

  const handleStatusSubmit = async (e) => {
    e.preventDefault();
    if (!statusTarget) return;
    setSaving(true);
    try {
      await qualityApi.updateIssueStatus(statusTarget.id, {
        status: nextStatus,
        resolutionNotes: resolutionNotes.trim() || null,
      });
      toast.success(`Updated status to ${nextStatus.replace(/_/g, ' ')}`);
      setStatusTarget(null);
      loadIssues();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update code issue status'));
    } finally {
      setSaving(false);
    }
  };

  const filteredRepos = projectId
    ? repositories.filter((r) => String(r.projectId) === String(projectId))
    : repositories;

  const canModify = Boolean(user);

  return (
    <div className="space-y-5">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">Code Issues</h2>
        <p className="text-xs text-slate-500">
          Static analysis and SonarQube findings with file locations, assignments, and resolution history.
        </p>
      </div>

      <Card className="p-3.5 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-2.5">
        <div className="relative">
          <Search className="h-4 w-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            type="text"
            placeholder="Search rule, file path, or title..."
            value={search}
            onChange={(e) => {
              setPage(0);
              setSearch(e.target.value);
            }}
            className="w-full pl-9 pr-3 py-2 text-xs rounded-lg border border-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500"
          />
        </div>

        <select
          aria-label="Filter by project"
          value={projectId}
          onChange={(e) => {
            setPage(0);
            setProjectId(e.target.value);
            setRepositoryId('');
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Projects</option>
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.name}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by repository"
          value={repositoryId}
          onChange={(e) => {
            setPage(0);
            setRepositoryId(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Repositories</option>
          {filteredRepos.map((r) => (
            <option key={r.id} value={r.id}>
              {r.fullName}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by severity"
          value={severity}
          onChange={(e) => {
            setPage(0);
            setSeverity(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Severities</option>
          {SEVERITIES.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by category"
          value={category}
          onChange={(e) => {
            setPage(0);
            setCategory(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Categories</option>
          {CATEGORIES.map((c) => (
            <option key={c} value={c}>
              {c.replace(/_/g, ' ')}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by status"
          value={status}
          onChange={(e) => {
            setPage(0);
            setStatus(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Statuses</option>
          {STATUSES.map((s) => (
            <option key={s} value={s}>
              {s.replace(/_/g, ' ')}
            </option>
          ))}
        </select>

        <select
          aria-label="Filter by detection source"
          value={source}
          onChange={(e) => {
            setPage(0);
            setSource(e.target.value);
          }}
          className="px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
        >
          <option value="">All Detection Sources</option>
          {SOURCES.map((s) => (
            <option key={s} value={s}>
              {s}
            </option>
          ))}
        </select>
      </Card>

      <ErrorBanner message={error} onRetry={loadIssues} />

      <Card>
        {loading ? (
          <SectionLoader label="Loading code issues..." />
        ) : data.content?.length === 0 ? (
          <EmptyState
            icon={Bug}
            title="No Code Issues Found"
            description="No code quality issues match the active filters or no static/SonarQube analysis has been ingested."
          />
        ) : (
          <>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="bg-slate-50 text-slate-500 border-b border-slate-100">
                  <tr>
                    <th className="px-4 py-2.5 font-medium">Issue & Location</th>
                    <th className="px-4 py-2.5 font-medium">Category</th>
                    <th className="px-4 py-2.5 font-medium">Severity</th>
                    <th className="px-4 py-2.5 font-medium">Source</th>
                    <th className="px-4 py-2.5 font-medium">Status</th>
                    <th className="px-4 py-2.5 font-medium">Assignee</th>
                    <th className="px-4 py-2.5 font-medium text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {data.content.map((issue) => (
                    <tr key={issue.id} className="hover:bg-slate-50/60">
                      <td className="px-4 py-3 max-w-sm">
                        <button
                          type="button"
                          onClick={() => openDetailModal(issue)}
                          className="font-medium text-slate-900 hover:text-indigo-600 text-left"
                        >
                          {issue.title}
                        </button>
                        <div className="text-[11px] text-slate-500 mt-0.5 flex items-center gap-1.5">
                          <FileCode2 className="h-3 w-3 shrink-0" />
                          <span className="truncate">
                            {issue.filePath || 'Unknown file'}
                            {issue.lineNumber != null ? `:${issue.lineNumber}` : ''}
                          </span>
                        </div>
                        <div className="text-[10px] text-slate-400 mt-0.5">
                          {issue.projectName}
                          {issue.repositoryName ? ` · ${issue.repositoryName}` : ''}
                          {issue.programmingLanguage ? ` · ${issue.programmingLanguage}` : ''}
                        </div>
                      </td>
                      <td className="px-4 py-3">
                        <Badge value={issue.category} />
                      </td>
                      <td className="px-4 py-3">
                        <Badge value={issue.severity} />
                      </td>
                      <td className="px-4 py-3">
                        <Badge>{issue.detectionSource}</Badge>
                      </td>
                      <td className="px-4 py-3">
                        <Badge value={issue.status} />
                      </td>
                      <td className="px-4 py-3 text-slate-700">{issue.assigneeName || 'Unassigned'}</td>
                      <td className="px-4 py-3 text-right">
                        <div className="inline-flex items-center gap-1.5">
                          <button
                            type="button"
                            onClick={() => openDetailModal(issue)}
                            className="px-2 py-1 rounded border border-slate-200 text-[11px] text-slate-700 hover:bg-slate-50"
                          >
                            Details
                          </button>
                          {canModify && (
                            <>
                              <button
                                type="button"
                                onClick={() => {
                                  setAssignTarget(issue);
                                  setSelectedAssigneeId(issue.assigneeId ? String(issue.assigneeId) : '');
                                }}
                                className="px-2 py-1 rounded border border-slate-200 text-[11px] text-slate-700 hover:bg-slate-50"
                              >
                                Assign
                              </button>
                              <button
                                type="button"
                                onClick={() => {
                                  setStatusTarget(issue);
                                  setNextStatus(issue.status);
                                  setResolutionNotes(issue.resolutionNotes || '');
                                }}
                                className="px-2 py-1 rounded border border-indigo-200 text-[11px] text-indigo-700 hover:bg-indigo-50"
                              >
                                Status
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
            <div className="px-4 py-3 border-t border-slate-100">
              <Pagination
                page={data.page}
                totalPages={data.totalPages}
                totalElements={data.totalElements}
                onPageChange={setPage}
              />
            </div>
          </>
        )}
      </Card>

      <Modal open={Boolean(detailModal)} onClose={() => setDetailModal(null)} title="Code Issue Details">
        {detailModal && (
          <div className="space-y-4 text-xs">
            <div>
              <h4 className="text-sm font-semibold text-slate-900">{detailModal.issue.title}</h4>
              <p className="text-slate-600 mt-1 whitespace-pre-wrap">{detailModal.issue.description || 'No description provided.'}</p>
            </div>
            <div className="grid grid-cols-2 gap-2.5 p-3 rounded-lg bg-slate-50 border border-slate-200">
              <div>
                <span className="text-slate-400 block">Rule</span>
                <span className="font-medium text-slate-800">{detailModal.issue.ruleId || 'N/A'}</span>
              </div>
              <div>
                <span className="text-slate-400 block">Source</span>
                <span className="font-medium text-slate-800">{detailModal.issue.detectionSource}</span>
              </div>
              <div>
                <span className="text-slate-400 block">File & Line</span>
                <span className="font-medium text-slate-800">
                  {detailModal.issue.filePath || 'N/A'}
                  {detailModal.issue.lineNumber != null ? `:${detailModal.issue.lineNumber}` : ''}
                </span>
              </div>
              <div>
                <span className="text-slate-400 block">First / Last Detected</span>
                <span className="font-medium text-slate-800">
                  {formatDateTime(detailModal.issue.firstDetectedAt)} / {formatDateTime(detailModal.issue.lastDetectedAt)}
                </span>
              </div>
            </div>

            <div>
              <h5 className="font-semibold text-slate-800 flex items-center gap-1.5 mb-2">
                <History className="h-3.5 w-3.5 text-indigo-600" />
                Resolution History
              </h5>
              {loadingDetail ? (
                <SectionLoader label="Loading history..." />
              ) : detailModal.resolutionHistory?.length === 0 ? (
                <p className="text-slate-400">No assignment or status updates recorded yet.</p>
              ) : (
                <ul className="space-y-2 max-h-48 overflow-y-auto">
                  {detailModal.resolutionHistory.map((item) => (
                    <li key={item.id} className="p-2 rounded border border-slate-100 bg-white">
                      <div className="flex items-center justify-between">
                        <span className="font-medium text-slate-800">{item.description}</span>
                        <span className="text-[11px] text-slate-400">{formatDateTime(item.createdAt)}</span>
                      </div>
                      <p className="text-[11px] text-slate-500 mt-0.5">By {item.actorName || 'System'}</p>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        )}
      </Modal>

      <Modal open={Boolean(assignTarget)} onClose={() => setAssignTarget(null)} title="Assign Code Issue">
        {assignTarget && (
          <form onSubmit={handleAssignSubmit} className="space-y-4">
            <p className="text-xs text-slate-600">
              Assign <span className="font-semibold text-slate-900">{assignTarget.title}</span> to a team member.
            </p>
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Developer</label>
              <select
                aria-label="Assignee"
                value={selectedAssigneeId}
                onChange={(e) => setSelectedAssigneeId(e.target.value)}
                className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
              >
                <option value="">Unassigned</option>
                {teamMembers.map((m) => (
                  <option key={m.userId} value={m.userId}>
                    {m.fullName} (@{m.username})
                  </option>
                ))}
              </select>
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setAssignTarget(null)}
                className="px-3 py-1.5 rounded-lg border border-slate-200 text-xs font-medium text-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={saving}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-medium hover:bg-indigo-700 disabled:opacity-60"
              >
                <UserPlus className="h-3.5 w-3.5" />
                Save Assignment
              </button>
            </div>
          </form>
        )}
      </Modal>

      <Modal open={Boolean(statusTarget)} onClose={() => setStatusTarget(null)} title="Update Code Issue Status">
        {statusTarget && (
          <form onSubmit={handleStatusSubmit} className="space-y-4">
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Status</label>
              <select
                aria-label="New Status"
                value={nextStatus}
                onChange={(e) => setNextStatus(e.target.value)}
                className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-indigo-500"
              >
                {STATUSES.map((s) => (
                  <option key={s} value={s}>
                    {s.replace(/_/g, ' ')}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-medium text-slate-700 mb-1">Resolution Notes</label>
              <textarea
                rows={3}
                value={resolutionNotes}
                onChange={(e) => setResolutionNotes(e.target.value)}
                placeholder="Document remediation or justification..."
                className="w-full px-3 py-2 text-xs rounded-lg border border-slate-200 focus:outline-none focus:ring-2 focus:ring-indigo-500"
              />
            </div>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setStatusTarget(null)}
                className="px-3 py-1.5 rounded-lg border border-slate-200 text-xs font-medium text-slate-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={saving}
                className="px-3 py-1.5 rounded-lg bg-indigo-600 text-white text-xs font-medium hover:bg-indigo-700 disabled:opacity-60"
              >
                Save Status
              </button>
            </div>
          </form>
        )}
      </Modal>
    </div>
  );
}
