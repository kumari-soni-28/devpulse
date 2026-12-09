import { useCallback, useEffect, useState } from 'react';
import { Download, Eye, FileBarChart2, FileText, Plus } from 'lucide-react';
import { projectApi, reportApi, teamApi } from '../api/services';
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
  'TEAM_WORKLOAD',
  'SPRINT_PERFORMANCE',
  'CODE_QUALITY',
  'PROJECT_HEALTH',
  'REPOSITORY_PERFORMANCE',
  'ISSUE_RESOLUTION',
  'SPRINT_SUMMARY',
];

export default function ReportsPage() {
  const { hasRole } = useAuth();
  const toast = useToast();
  const canGenerate = hasRole('ADMIN', 'PROJECT_MANAGER');

  const [projects, setProjects] = useState([]);
  const [members, setMembers] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [reports, setReports] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [exportingId, setExportingId] = useState(null);
  const [error, setError] = useState('');

  // Custom live preview & export filters
  const [builder, setBuilder] = useState({
    reportType: 'WEEKLY_PROJECT',
    developerId: '',
    periodStart: new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10),
    periodEnd: new Date().toISOString().slice(0, 10),
  });
  const [previewData, setPreviewData] = useState(null);
  const [previewLoading, setPreviewLoading] = useState(false);
  const [customExporting, setCustomExporting] = useState('');
  const [builderError, setBuilderError] = useState('');

  // Modal for persisted report generation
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
        if (teamApi?.listMembers) {
          try {
            const memRes = await teamApi.listMembers({ page: 0, size: 50 });
            setMembers(memRes.content || memRes || []);
          } catch {
            setMembers([]);
          }
        }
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

  const triggerBlobDownload = (blob, filename) => {
    const url = window.URL.createObjectURL(new Blob([blob]));
    const link = document.createElement('a');
    link.href = url;
    link.setAttribute('download', filename);
    document.body.appendChild(link);
    link.click();
    link.remove();
    window.URL.revokeObjectURL(url);
  };

  const handleDownload = async (reportId, format) => {
    setExportingId(`${reportId}-${format}`);
    try {
      const blob = await reportApi.exportReport(reportId, format);
      triggerBlobDownload(blob, `devpulse-report-${reportId}.${format}`);
      toast.success(`Downloaded ${format.toUpperCase()} report`);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to export report'));
    } finally {
      setExportingId(null);
    }
  };

  const validateBuilderDates = () => {
    if (!selectedProjectId) {
      setBuilderError('Select a project before previewing or exporting.');
      return false;
    }
    if (builder.periodEnd < builder.periodStart) {
      setBuilderError('Period End cannot be before Period Start.');
      return false;
    }
    setBuilderError('');
    return true;
  };

  const handlePreview = async () => {
    if (!validateBuilderDates() || typeof reportApi.preview !== 'function') return;
    setPreviewLoading(true);
    try {
      const res = await reportApi.preview({
        projectId: Number(selectedProjectId),
        reportType: builder.reportType,
        periodStart: builder.periodStart,
        periodEnd: builder.periodEnd,
        ...(builder.developerId ? { developerId: Number(builder.developerId) } : {}),
      });
      setPreviewData(res);
    } catch (err) {
      const msg = getErrorMessage(err, 'Failed to build report preview');
      setBuilderError(msg);
      toast.error(msg);
    } finally {
      setPreviewLoading(false);
    }
  };

  const handleCustomExport = async (format) => {
    if (!validateBuilderDates() || typeof reportApi.exportCustom !== 'function') return;
    setCustomExporting(format);
    try {
      const blob = await reportApi.exportCustom({
        projectId: Number(selectedProjectId),
        reportType: builder.reportType,
        periodStart: builder.periodStart,
        periodEnd: builder.periodEnd,
        ...(builder.developerId ? { developerId: Number(builder.developerId) } : {}),
        format,
      });
      triggerBlobDownload(blob, `devpulse-${builder.reportType.toLowerCase()}.${format}`);
      toast.success(`Exported ${format.toUpperCase()} report`);
    } catch (err) {
      const msg = getErrorMessage(err, `Failed to export ${format.toUpperCase()} report`);
      setBuilderError(msg);
      toast.error(msg);
    } finally {
      setCustomExporting('');
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Engineering Reports & Exports</h2>
          <p className="text-xs text-slate-500">
            Preview analytics, workload, sprint, quality, and health reports or download branded PDF and sanitized CSV exports.
          </p>
        </div>
        <div className="flex items-center gap-2.5">
          <select
            aria-label="Select Project"
            value={selectedProjectId}
            onChange={(e) => {
              setPage(0);
              setPreviewData(null);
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

      {/* Interactive Report Builder & Live Preview */}
      <Card>
        <CardHeader
          title="Exportable Report Builder"
          subtitle="Filter by domain, developer, and date range, then preview live or export to PDF / CSV"
        />
        <div className="p-5 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-3">
            <div>
              <label className="block text-[11px] font-semibold text-slate-600 mb-1">Report Type</label>
              <select
                aria-label="Export Report Type"
                value={builder.reportType}
                onChange={(e) => setBuilder({ ...builder, reportType: e.target.value })}
                className="w-full px-3 py-2 text-xs border border-slate-200 rounded-lg bg-white"
              >
                {REPORT_TYPES.map((t) => (
                  <option key={t} value={t}>
                    {t.replace(/_/g, ' ')}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-[11px] font-semibold text-slate-600 mb-1">Developer (Optional)</label>
              <select
                aria-label="Filter by Developer"
                value={builder.developerId}
                onChange={(e) => setBuilder({ ...builder, developerId: e.target.value })}
                className="w-full px-3 py-2 text-xs border border-slate-200 rounded-lg bg-white"
              >
                <option value="">All Project Contributors</option>
                {members.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.fullName || m.username} (@{m.username})
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-[11px] font-semibold text-slate-600 mb-1">Period Start</label>
              <input
                type="date"
                aria-label="Export Period Start"
                value={builder.periodStart}
                onChange={(e) => setBuilder({ ...builder, periodStart: e.target.value })}
                className="w-full px-3 py-2 text-xs border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-[11px] font-semibold text-slate-600 mb-1">Period End</label>
              <input
                type="date"
                aria-label="Export Period End"
                value={builder.periodEnd}
                onChange={(e) => setBuilder({ ...builder, periodEnd: e.target.value })}
                className="w-full px-3 py-2 text-xs border border-slate-200 rounded-lg"
              />
            </div>
          </div>

          {builderError && (
            <div role="alert" className="p-2.5 rounded-lg bg-rose-50 border border-rose-200 text-xs text-rose-700">
              {builderError}
            </div>
          )}

          <div className="flex flex-wrap items-center gap-2.5">
            <button
              type="button"
              disabled={previewLoading || !selectedProjectId}
              onClick={handlePreview}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-slate-900 hover:bg-slate-800 text-white text-xs font-semibold disabled:opacity-50"
            >
              <Eye className="h-3.5 w-3.5" />
              {previewLoading ? 'Building Preview...' : 'Preview Report'}
            </button>
            <button
              type="button"
              disabled={customExporting === 'pdf' || !selectedProjectId}
              onClick={() => handleCustomExport('pdf')}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold disabled:opacity-50"
            >
              <FileText className="h-3.5 w-3.5" />
              {customExporting === 'pdf' ? 'Exporting PDF...' : 'Export PDF'}
            </button>
            <button
              type="button"
              disabled={customExporting === 'csv' || !selectedProjectId}
              onClick={() => handleCustomExport('csv')}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 text-slate-700 text-xs font-semibold disabled:opacity-50"
            >
              <Download className="h-3.5 w-3.5" />
              {customExporting === 'csv' ? 'Exporting CSV...' : 'Export CSV'}
            </button>
          </div>

          {previewData && (
            <div className="mt-4 pt-4 border-t border-slate-100 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h4 className="text-sm font-semibold text-slate-900">{previewData.title}</h4>
                  <p className="text-[11px] text-slate-500">
                    {previewData.projectKey} — {previewData.projectName} · {previewData.periodStart} to {previewData.periodEnd}
                    {previewData.developerName ? ` · Filter: ${previewData.developerName}` : ''}
                  </p>
                </div>
                <Badge variant="indigo">{previewData.totalRowCount} rows</Badge>
              </div>

              {previewData.summaryMetrics?.length > 0 && (
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2.5">
                  {previewData.summaryMetrics.map((m) => (
                    <div key={m.label} className="p-3 rounded-lg bg-slate-50 border border-slate-200/70">
                      <p className="text-[10px] uppercase text-slate-500">{m.label}</p>
                      <p className="text-sm font-bold text-slate-900 mt-0.5">{m.value}</p>
                    </div>
                  ))}
                </div>
              )}

              {previewData.chartBars?.length > 0 && (
                <div className="space-y-1.5 p-3 rounded-lg bg-slate-50/70 border border-slate-200/70">
                  <p className="text-[11px] font-semibold text-slate-700 mb-2">Metric Visual Summary</p>
                  {(() => {
                    const maxVal = Math.max(1, ...previewData.chartBars.map((b) => Number(b.value) || 0));
                    return previewData.chartBars.map((b) => (
                      <div key={b.label} className="flex items-center gap-3 text-xs">
                        <span className="w-36 truncate text-slate-600">{b.label}</span>
                        <div className="flex-1 h-2.5 bg-slate-200 rounded-full overflow-hidden">
                          <div
                            className="h-full bg-indigo-600 rounded-full"
                            style={{ width: `${Math.max(4, Math.round(((Number(b.value) || 0) / maxVal) * 100))}%` }}
                          />
                        </div>
                        <span className="w-24 text-right font-semibold text-slate-800">{b.displayValue}</span>
                      </div>
                    ));
                  })()}
                </div>
              )}

              <div className="overflow-x-auto border border-slate-200 rounded-lg">
                <table className="w-full text-left text-xs">
                  <thead className="bg-slate-900 text-white text-[10px] uppercase">
                    <tr>
                      {previewData.tableHeaders?.map((h) => (
                        <th key={h} className="px-3 py-2">{h}</th>
                      ))}
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {!previewData.tableRows || previewData.tableRows.length === 0 ? (
                      <tr>
                        <td colSpan={previewData.tableHeaders?.length || 1} className="px-3 py-4 text-center text-slate-500">
                          No matching records found for selected filters.
                        </td>
                      </tr>
                    ) : (
                      previewData.tableRows.map((row, idx) => (
                        <tr key={idx} className="hover:bg-slate-50">
                          {row.map((cell, cIdx) => (
                            <td key={cIdx} className="px-3 py-2 text-slate-700">{cell}</td>
                          ))}
                        </tr>
                      ))
                    )}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </div>
      </Card>

      {/* Persisted Historical Reports */}
      <Card>
        <CardHeader title="Generated Reports" subtitle="Persisted PostgreSQL reports ready for PDF/CSV/JSON download" />
        {loading ? (
          <SectionLoader label="Loading reports..." />
        ) : reports.content.length === 0 ? (
          <EmptyState
            icon={FileBarChart2}
            title="No reports generated for this project"
            description="Generate a weekly, monthly, workload, sprint, quality, or health report."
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
                    <div className="flex flex-wrap items-center gap-2 shrink-0">
                      <button
                        type="button"
                        disabled={exportingId === `${rep.id}-pdf`}
                        onClick={() => handleDownload(rep.id, 'pdf')}
                        className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-indigo-200 bg-indigo-50 hover:bg-indigo-100 text-xs font-semibold text-indigo-700"
                      >
                        <FileText className="h-3.5 w-3.5" />
                        {exportingId === `${rep.id}-pdf` ? 'Exporting...' : 'Download PDF'}
                      </button>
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
