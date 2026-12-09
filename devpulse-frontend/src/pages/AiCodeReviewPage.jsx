import { useCallback, useEffect, useState } from 'react';
import {
  AlertTriangle,
  Bot,
  CheckCircle2,
  FileCode2,
  GitPullRequest,
  Lock,
  Sparkles,
  XCircle,
} from 'lucide-react';
import { aiReviewApi, projectApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Pagination from '../components/common/Pagination';
import { formatDateTime } from '../utils/formatters';

const SEVERITIES = ['ALL', 'CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
const FOCUS_AREA_OPTIONS = [
  'Security vulnerabilities',
  'Bugs & edge cases',
  'Performance',
  'Maintainability',
  'Best practices',
];

const SEVERITY_BADGE = {
  CRITICAL: 'danger',
  HIGH: 'warning',
  MEDIUM: 'indigo',
  LOW: 'neutral',
  INFORMATIONAL: 'neutral',
};

const FINDING_STATUS_BADGE = {
  OPEN: 'warning',
  REVIEWED: 'success',
  DISMISSED: 'neutral',
};

export default function AiCodeReviewPage() {
  const toast = useToast();
  const [config, setConfig] = useState(null);
  const [projects, setProjects] = useState([]);
  const [selectedProjectId, setSelectedProjectId] = useState('');
  const [pullRequests, setPullRequests] = useState([]);
  const [selectedPrId, setSelectedPrId] = useState('');
  const [focusAreas, setFocusAreas] = useState([]);

  const [history, setHistory] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [historyPage, setHistoryPage] = useState(0);
  const [activeReview, setActiveReview] = useState(null);
  const [severityFilter, setSeverityFilter] = useState('ALL');

  const [loading, setLoading] = useState(true);
  const [runningReview, setRunningReview] = useState(false);
  const [updatingFindingId, setUpdatingFindingId] = useState(null);
  const [error, setError] = useState('');

  const loadWorkspace = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const projParam = selectedProjectId ? { projectId: selectedProjectId } : {};
      const [cfgRes, projRes, prRes, histRes] = await Promise.all([
        aiReviewApi.getConfig(),
        projectApi.list({ page: 0, size: 50 }),
        aiReviewApi.listPullRequests({ ...projParam, page: 0, size: 50 }),
        aiReviewApi.listHistory({ ...projParam, page: historyPage, size: 10 }),
      ]);
      setConfig(cfgRes);
      setProjects(projRes.content || []);
      const prList = prRes.content || [];
      setPullRequests(prList);
      setSelectedPrId((prev) => {
        if (prev && prList.some((p) => String(p.id) === String(prev))) {
          return prev;
        }
        return prList[0]?.id ? String(prList[0].id) : '';
      });
      setHistory(histRes);
      if (!activeReview && histRes.content?.length > 0) {
        const detailed = await aiReviewApi.getById(histRes.content[0].id);
        setActiveReview(detailed);
      }
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load AI code review workspace'));
    } finally {
      setLoading(false);
    }
  }, [selectedProjectId, historyPage]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    loadWorkspace();
  }, [loadWorkspace]);

  const handleSelectReview = async (reviewId) => {
    try {
      const detailed = await aiReviewApi.getById(reviewId);
      setActiveReview(detailed);
      setSeverityFilter('ALL');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to load review details'));
    }
  };

  const handleTriggerReview = async (e) => {
    e.preventDefault();
    if (!selectedPrId) {
      toast.error('Please select a synced pull request first');
      return;
    }
    setRunningReview(true);
    setError('');
    try {
      const created = await aiReviewApi.triggerReview(selectedPrId, { focusAreas });
      setActiveReview(created);
      setSeverityFilter('ALL');
      toast.success(`Advisory AI review completed for PR #${created.prNumber}`);
      const histRes = await aiReviewApi.listHistory({
        ...(selectedProjectId ? { projectId: selectedProjectId } : {}),
        page: 0,
        size: 10,
      });
      setHistoryPage(0);
      setHistory(histRes);
    } catch (err) {
      const msg = getErrorMessage(err, 'AI review failed');
      setError(msg);
      toast.error(msg);
    } finally {
      setRunningReview(false);
    }
  };

  const handleFindingStatus = async (findingId, status) => {
    setUpdatingFindingId(findingId);
    try {
      const updated = await aiReviewApi.updateFindingStatus(findingId, status);
      setActiveReview((prev) =>
        prev
          ? {
              ...prev,
              findings: (prev.findings || []).map((f) => (f.id === findingId ? updated : f)),
            }
          : prev
      );
      toast.success(`Finding marked as ${status.toLowerCase()}`);
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update finding status'));
    } finally {
      setUpdatingFindingId(null);
    }
  };

  const toggleFocusArea = (area) => {
    setFocusAreas((prev) => (prev.includes(area) ? prev.filter((a) => a !== area) : [...prev, area]));
  };

  const filteredFindings = (activeReview?.findings || []).filter(
    (f) => severityFilter === 'ALL' || f.severity === severityFilter
  );

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">AI Code Review Assistant</h2>
          <p className="text-xs text-slate-500">
            Advisory security, quality, and maintainability analysis on GitHub pull request diffs with secret redaction.
          </p>
        </div>
        <select
          aria-label="Filter by project"
          value={selectedProjectId}
          onChange={(e) => {
            setHistoryPage(0);
            setSelectedProjectId(e.target.value);
          }}
          className="px-3 py-1.5 text-xs font-medium bg-white border border-slate-200 rounded-lg"
        >
          <option value="">All Accessible Projects</option>
          {projects.map((p) => (
            <option key={p.id} value={p.id}>
              {p.projectKey} — {p.name}
            </option>
          ))}
        </select>
      </div>

      {/* Mandatory Advisory Banner */}
      <div className="flex items-start gap-2.5 p-3.5 rounded-xl bg-indigo-50/80 border border-indigo-200 text-xs text-indigo-900">
        <Bot className="h-4 w-4 text-indigo-600 shrink-0 mt-0.5" />
        <div>
          <span className="font-semibold">Advisory Review Only:</span> Suggestions are generated by a configurable external AI model after secret redaction. Human engineering verification is required; DevPulse never automatically edits source code or merges pull requests.
        </div>
      </div>

      {/* Unavailable Provider Notice */}
      {config && (!config.enabled || !config.configured) && (
        <div
          role="status"
          className="flex items-start gap-2.5 p-3.5 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900"
        >
          <AlertTriangle className="h-4 w-4 text-amber-600 shrink-0 mt-0.5" />
          <div>
            <p className="font-semibold">External AI Provider Unavailable</p>
            <p className="mt-0.5">{config.statusMessage}</p>
          </div>
        </div>
      )}

      <ErrorBanner message={error} onRetry={loadWorkspace} />

      {/* Trigger Review Form */}
      <Card>
        <CardHeader
          title="Analyze Pull Request Diff"
          subtitle={
            config
              ? `Provider: ${config.provider} · Model: ${config.model} · Max diff: ${(config.maxDiffChars || 0).toLocaleString()} chars`
              : 'Loading AI provider metadata...'
          }
        />
        <form onSubmit={handleTriggerReview} className="p-5 space-y-4">
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-3 items-end">
            <div className="lg:col-span-2">
              <label className="block text-xs font-semibold text-slate-700 mb-1">Pull Request</label>
              <select
                aria-label="Pull Request"
                value={selectedPrId}
                onChange={(e) => setSelectedPrId(e.target.value)}
                className="w-full px-3 py-2 text-xs font-medium border border-slate-200 rounded-lg bg-white"
              >
                {pullRequests.length === 0 && <option value="">No synced pull requests available</option>}
                {pullRequests.map((pr) => (
                  <option key={pr.id} value={pr.id}>
                    [{pr.projectKey}] {pr.repositoryFullName} #{pr.prNumber} — {pr.title} ({pr.state})
                  </option>
                ))}
              </select>
            </div>
            <button
              type="submit"
              disabled={runningReview || !selectedPrId || (config && (!config.enabled || !config.configured))}
              className="inline-flex items-center justify-center gap-1.5 px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold disabled:opacity-50"
            >
              <Sparkles className="h-3.5 w-3.5" />
              {runningReview ? 'Analyzing Diff...' : 'Run AI Code Review'}
            </button>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <span className="text-[11px] font-medium text-slate-500">Focus areas:</span>
            {FOCUS_AREA_OPTIONS.map((area) => {
              const selected = focusAreas.includes(area);
              return (
                <button
                  key={area}
                  type="button"
                  onClick={() => toggleFocusArea(area)}
                  className={`px-2.5 py-1 rounded-full text-[11px] font-medium border transition-colors ${
                    selected
                      ? 'bg-indigo-600 text-white border-indigo-600'
                      : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
                  }`}
                >
                  {area}
                </button>
              );
            })}
          </div>
        </form>
      </Card>

      {loading ? (
        <SectionLoader label="Loading AI reviews..." />
      ) : (
        <div className="grid grid-cols-1 xl:grid-cols-3 gap-5">
          {/* Selected Review Details & Findings */}
          <div className="xl:col-span-2 space-y-4">
            <Card>
              <CardHeader
                title={
                  activeReview
                    ? `PR #${activeReview.prNumber}: ${activeReview.prTitle}`
                    : 'Review Findings'
                }
                subtitle={
                  activeReview
                    ? `${activeReview.repositoryFullName} · Reviewed by @${activeReview.requestedByUsername || 'system'} · ${formatDateTime(activeReview.createdAt)}`
                    : 'Select a review from history or analyze a pull request'
                }
              />
              {!activeReview ? (
                <EmptyState
                  icon={GitPullRequest}
                  title="No AI code review selected"
                  description="Trigger a new pull request review or pick an earlier run from Review History."
                />
              ) : (
                <div className="p-5 space-y-4">
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant="indigo">{activeReview.model}</Badge>
                    <Badge variant="neutral">{activeReview.filesAnalyzed} files analyzed</Badge>
                    <Badge variant={activeReview.secretsRedacted > 0 ? 'warning' : 'success'}>
                      <Lock className="h-3 w-3 mr-1" />
                      {activeReview.secretsRedacted} secrets redacted
                    </Badge>
                    {activeReview.diffTruncated && (
                      <Badge variant="warning">Diff truncated to safety cap</Badge>
                    )}
                  </div>

                  <div className="p-3.5 rounded-lg bg-slate-50 border border-slate-200/80 text-xs text-slate-700 leading-relaxed">
                    <p className="font-semibold text-slate-900 mb-1">Review Summary</p>
                    <p>{activeReview.summary}</p>
                    <p className="text-[11px] text-slate-500 mt-2 italic">{activeReview.advisoryNotice}</p>
                  </div>

                  {/* Severity Filters */}
                  <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      {SEVERITIES.map((sev) => (
                        <button
                          key={sev}
                          type="button"
                          onClick={() => setSeverityFilter(sev)}
                          className={`px-2.5 py-1 rounded-lg text-[11px] font-semibold border ${
                            severityFilter === sev
                              ? 'bg-slate-900 text-white border-slate-900'
                              : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
                          }`}
                        >
                          {sev}
                        </button>
                      ))}
                    </div>
                    <span className="text-xs text-slate-500">
                      Showing {filteredFindings.length} of {activeReview.findings?.length || 0} findings
                    </span>
                  </div>

                  {filteredFindings.length === 0 ? (
                    <div className="p-6 text-center text-xs text-slate-500 border border-dashed border-slate-200 rounded-lg">
                      No findings match severity filter {severityFilter}.
                    </div>
                  ) : (
                    <div className="space-y-3">
                      {filteredFindings.map((finding) => (
                        <div
                          key={finding.id}
                          className="p-4 rounded-xl border border-slate-200/90 bg-white space-y-2.5"
                        >
                          <div className="flex flex-wrap items-start justify-between gap-2">
                            <div className="flex flex-wrap items-center gap-2">
                              <Badge variant={SEVERITY_BADGE[finding.severity] || 'neutral'}>
                                {finding.severity}
                              </Badge>
                              <Badge variant="neutral">{finding.category.replace(/_/g, ' ')}</Badge>
                              <Badge variant={FINDING_STATUS_BADGE[finding.status] || 'neutral'}>
                                {finding.status}
                              </Badge>
                            </div>
                            <div className="flex items-center gap-1.5">
                              {finding.status !== 'REVIEWED' && (
                                <button
                                  type="button"
                                  disabled={updatingFindingId === finding.id}
                                  onClick={() => handleFindingStatus(finding.id, 'REVIEWED')}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md text-[11px] font-semibold bg-emerald-50 text-emerald-700 hover:bg-emerald-100 border border-emerald-200"
                                >
                                  <CheckCircle2 className="h-3 w-3" />
                                  Mark Reviewed
                                </button>
                              )}
                              {finding.status !== 'DISMISSED' && (
                                <button
                                  type="button"
                                  disabled={updatingFindingId === finding.id}
                                  onClick={() => handleFindingStatus(finding.id, 'DISMISSED')}
                                  className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md text-[11px] font-semibold bg-slate-50 text-slate-600 hover:bg-slate-100 border border-slate-200"
                                >
                                  <XCircle className="h-3 w-3" />
                                  Dismiss
                                </button>
                              )}
                            </div>
                          </div>

                          <h4 className="text-sm font-semibold text-slate-900">{finding.title}</h4>
                          {finding.filePath && (
                            <p className="inline-flex items-center gap-1 text-[11px] font-mono text-slate-600 bg-slate-100 px-2 py-0.5 rounded">
                              <FileCode2 className="h-3 w-3" />
                              {finding.filePath}
                              {finding.lineReference ? ` (${finding.lineReference})` : ''}
                            </p>
                          )}
                          <p className="text-xs text-slate-700">{finding.description}</p>
                          <div className="p-2.5 rounded-lg bg-indigo-50/60 border border-indigo-100 text-xs text-slate-800">
                            <span className="font-semibold text-indigo-800">Advisory suggestion: </span>
                            {finding.suggestion}
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              )}
            </Card>
          </div>

          {/* Review History */}
          <div>
            <Card>
              <CardHeader title="Review History" subtitle={`${history.totalElements} completed reviews`} />
              {history.content.length === 0 ? (
                <EmptyState
                  icon={Bot}
                  title="No review history yet"
                  description="Completed AI code reviews appear here."
                />
              ) : (
                <>
                  <div className="divide-y divide-slate-100">
                    {history.content.map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        onClick={() => handleSelectReview(item.id)}
                        className={`w-full text-left p-4 hover:bg-slate-50 transition-colors ${
                          activeReview?.id === item.id ? 'bg-indigo-50/50 border-l-2 border-indigo-600' : ''
                        }`}
                      >
                        <div className="flex items-center justify-between gap-2">
                          <span className="text-xs font-semibold text-slate-900 truncate">
                            PR #{item.prNumber} · {item.prTitle}
                          </span>
                          <Badge variant={item.criticalCount + item.highCount > 0 ? 'warning' : 'success'}>
                            {item.findingsCount} findings
                          </Badge>
                        </div>
                        <p className="text-[11px] text-slate-500 mt-1 truncate">{item.repositoryFullName}</p>
                        <p className="text-[10px] text-slate-400 mt-0.5">{formatDateTime(item.createdAt)}</p>
                      </button>
                    ))}
                  </div>
                  <Pagination
                    page={history.page}
                    totalPages={history.totalPages}
                    totalElements={history.totalElements}
                    onPageChange={setHistoryPage}
                  />
                </>
              )}
            </Card>
          </div>
        </div>
      )}
    </div>
  );
}
