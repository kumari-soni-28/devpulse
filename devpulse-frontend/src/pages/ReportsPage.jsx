import { useCallback, useEffect, useState } from 'react';
import { Download, FileBarChart2, Plus } from 'lucide-react';
import { projectApi, reportApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatDate, formatDateTime } from '../utils/formatters';

const REPORT_TYPES = [
  'WEEKLY_PROJECT',
  'MONTHLY_PROJECT',
  'DEVELOPER_PRODUCTIVITY',
  'REPOSITORY_PERFORMANCE',
  'ISSUE_RESOLUTION',
  'SPRINT_SUMMARY',
  'CODE_QUALITY',
];

export default function ReportsPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canGenerate = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [projects, setProjects] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [reports, setReports] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [exportingId, setExportingId] = useState(null);
  const [error, setError] = useState('');

  const [modalOpen, setModalOpen] = useState(false);
  const [form, setForm] = useState({
    projectId: '',
    title: '',
    reportType: 'WEEKLY_PROJECT',
    periodStart: new Date(Date.now() - 7 * 86400000).toISOString().slice(0, 10),
    periodEnd: new Date().toISOString().slice(0, 10),
  });
  const [generating, setGenerating] = useState(false);

  const loadProjectsAndReports = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const projRes = await projectApi.list({ page: 0, size: 50 });
      const projList = projRes.content || [];
      setProjects(projList);

      const activeProjId = selectedProjectId || (projList[0]?.id ? String(projList[0].id) : '');
      if (activeProjId && !selectedProjectId) {
        setSelectedProjectId(activeProjId);
        setForm((f) => ({ ...f, projectId: activeProjId }));
      }
      if (activeProjId) {
        const repRes = await reportApi.list({ projectId: activeProjId, page, size: 10 });
        setReports(repRes);
      } else {
        setReports({ content: [], page: 0, totalPages: 0, totalElements: 0 });
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load reports'));
    } finally {
      setLoading(false);
    }
  }, [selectedProjectId, page]);

  useEffect(() => {
    loadProjectsAndReports();
  }, [loadProjectsAndReports]);

  const handleGenerate = async (e) => {
    e.preventDefault();
    setGenerating(true);
    try {
      await reportApi.generate({
        ...form,
        projectId: Number(form.projectId),
      });
      toast.success('Report generated and persisted');
      setModalOpen(false);
      setForm((f) => ({ ...f, title: '' }));
      loadProjectsAndReports();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to generate report'));
    } finally {
      setGenerating(false);
    }
  };

  const handleDownload = async (reportId, format) => {
    setExportingId(`${reportId}-${format}`);
    try {
      const blob = await reportApi.exportReport(reportId, format);
      const url = window.URL.createObjectURL(new Blob([blob]));
      const link = document.createElement('a');
      link.href = url;
      link.setAttribute('download', `devpulse-report-${reportId}.${format}`);
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.URL.revokeObjectURL(url);
      toast.success(`Downloaded ${format.toUpperCase()} report`);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to export report'));
    } finally {
      setExportingId(null);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Engineering Reports</h2>
          <p className="text-xs text-slate-500">
            Generate weekly, monthly, developer, repository, and issue reports with downloadable CSV/JSON exports.
          </p>
        </div>
        <div className="flex items-center gap-2.5">
          <select
            value={selectedProjectId}
            onChange={(e) => {
              setPage(0);
              setSelectedProjectId(e.target.value);
              setForm((f) => ({ ...f, projectId: e.target.value }));
            }}
            className="px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg"
          >
            {projects.length === 0 && <option value="">No projects</option>}
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.projectKey} — {p.name}
              </option>
            ))}
          </select>
          {canGenerate && projects.length > 0 && (
            <button
              type="button"
              onClick={() => setModalOpen(true)}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold"
            >
              <Plus className="h-4 w-4" />
              Generate Report
            </button>
          )}
        </div>
      </div>

      <ErrorBanner message={error} onRetry={loadProjectsAndReports} />

      <Card>
        <CardHeader title="Generated Reports" subtitle="Persisted PostgreSQL reports ready for CSV/JSON download" />
        {loading ? (
          <SectionLoader label="Loading reports..." />
        ) : reports.content.length === 0 ? (
          <EmptyState
            icon={FileBarChart2}
            title="No reports generated for this project"
            description="Generate a weekly, monthly, developer, repository, or issue resolution report."
          />
        ) : (
          <>
            <div className="divide-y divide-slate-100">
              {reports.content.map((rep) => (
                <div key={rep.id} className="p-5 space-y-3">
                  <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-3">
                    <div>
                      <div className="flex items-center gap-2.5">
                        <h4 className="text-sm font-semibold text-slate-900">{rep.title}</h4>
                        <Badge variant="indigo">{rep.reportType.replace(/_/g, ' ')}</Badge>
                      </div>
                      <p className="text-xs text-slate-500 mt-1">
                        Period: {formatDate(rep.periodStart)} – {formatDate(rep.periodEnd)} · Generated by @{rep.generatedByUsername} on{' '}
                        {formatDateTime(rep.generatedAt)}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <button
                        type="button"
                        disabled={exportingId === `${rep.id}-csv`}
                        onClick={() => handleDownload(rep.id, 'csv')}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700"
                      >
                        <Download className="h-3.5 w-3.5" />
                        {exportingId === `${rep.id}-csv` ? 'Exporting...' : 'Download CSV'}
                      </button>
                      <button
                        type="button"
                        disabled={exportingId === `${rep.id}-json`}
                        onClick={() => handleDownload(rep.id, 'json')}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700"
                      >
                        <Download className="h-3.5 w-3.5" />
                        JSON
                      </button>
                    </div>
                  </div>

                  <div className="grid grid-cols-3 sm:grid-cols-6 gap-3 text-center">
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">Commits</p>
                      <p className="text-sm font-semibold text-slate-900 tabular-nums">{rep.totalCommits}</p>
                    </div>
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">PRs</p>
                      <p className="text-sm font-semibold text-slate-900 tabular-nums">{rep.totalPullRequests}</p>
                    </div>
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">Merged</p>
                      <p className="text-sm font-semibold text-violet-700 tabular-nums">{rep.mergedPullRequests}</p>
                    </div>
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">Open Iss</p>
                      <p className="text-sm font-semibold text-amber-700 tabular-nums">{rep.openIssuesCount}</p>
                    </div>
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">Resolved</p>
                      <p className="text-sm font-semibold text-emerald-700 tabular-nums">{rep.resolvedIssuesCount}</p>
                    </div>
                    <div className="px-2.5 py-1.5 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] text-slate-500 uppercase">Tasks Done</p>
                      <p className="text-sm font-semibold text-indigo-700 tabular-nums">{rep.completedTasksCount}</p>
                    </div>
                  </div>
                </div>
              ))}
            </div>
            <Pagination page={reports.page} totalPages={reports.totalPages} totalElements={reports.totalElements} onPageChange={setPage} />
          </>
        )}
      </Card>

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title="Generate Project Report">
        <form onSubmit={handleGenerate} className="space-y-4">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Project *</label>
            <select
              value={form.projectId}
              onChange={(e) => setForm({ ...form, projectId: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
              required
            >
              {projects.map((p) => (
                <option key={p.id} value={p.id}>
                  {p.projectKey} — {p.name}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Report Title *</label>
            <input
              type="text"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="Weekly Engineering Pulse"
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Report Type *</label>
            <select
              value={form.reportType}
              onChange={(e) => setForm({ ...form, reportType: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg bg-white"
            >
              {REPORT_TYPES.map((t) => (
                <option key={t} value={t}>
                  {t.replace(/_/g, ' ')}
                </option>
              ))}
            </select>
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Period Start *</label>
              <input
                type="date"
                value={form.periodStart}
                onChange={(e) => setForm({ ...form, periodStart: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Period End *</label>
              <input
                type="date"
                value={form.periodEnd}
                onChange={(e) => setForm({ ...form, periodEnd: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
          </div>
          <div className="flex justify-end gap-2 pt-2">
            <button type="button" onClick={() => setModalOpen(false)} className="px-4 py-2 text-xs font-semibold text-slate-600">
              Cancel
            </button>
            <button
              type="submit"
              disabled={generating}
              className="px-4 py-2 text-xs font-semibold text-white bg-indigo-600 hover:bg-indigo-700 rounded-lg disabled:opacity-60"
            >
              {generating ? 'Generating...' : 'Generate Report'}
            </button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
