import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import {
  ArrowLeft,
  Bug,
  ExternalLink,
  GitBranch,
  GitCommit,
  GitFork,
  GitPullRequest,
  Globe,
  Lock,
  RefreshCw,
  Star,
  Users,
} from 'lucide-react';
import { repositoryApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Pagination from '../components/common/Pagination';
import { formatCountdown, formatDateTime, formatRelativeTime } from '../utils/formatters';

export default function RepositoryDetailsPage() {
  const { id } = useParams();
  const toast = useToast();

  const [details, setDetails] = useState(null);
  const [tab, setTab] = useState('commits');
  const [commits, setCommits] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [prs, setPrs] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [issues, setIssues] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [loading, setLoading] = useState(true);
  const [syncing, setSyncing] = useState(false);
  const [error, setError] = useState('');

  const loadDetails = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [det, cRes, prRes, issRes] = await Promise.all([
        repositoryApi.getDetails(id),
        repositoryApi.getCommits(id, { page: 0, size: 10 }),
        repositoryApi.getPullRequests(id, { page: 0, size: 10 }),
        repositoryApi.getIssues(id, { page: 0, size: 10 }),
      ]);
      setDetails(det);
      setCommits(cRes);
      setPrs(prRes);
      setIssues(issRes);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load repository details'));
    } finally {
      setLoading(false);
    }
  }, [id]);

  useEffect(() => {
    loadDetails();
  }, [loadDetails]);

  const handlePageChange = async (newPage) => {
    try {
      if (tab === 'commits') {
        setCommits(await repositoryApi.getCommits(id, { page: newPage, size: 10 }));
      } else if (tab === 'prs') {
        setPrs(await repositoryApi.getPullRequests(id, { page: newPage, size: 10 }));
      } else if (tab === 'issues') {
        setIssues(await repositoryApi.getIssues(id, { page: newPage, size: 10 }));
      }
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handleSync = async () => {
    setSyncing(true);
    try {
      await repositoryApi.sync(id);
      toast.success('Repository synchronized with GitHub');
      await loadDetails();
    } catch (err) {
      toast.error(getErrorMessage(err, 'GitHub sync failed'));
      await loadDetails();
    } finally {
      setSyncing(false);
    }
  };

  if (loading) return <SectionLoader label="Loading repository telemetry..." />;
  if (error) return <ErrorBanner message={error} onRetry={loadDetails} />;
  if (!details) return null;

  const { repository, contributors } = details;
  const nowMs = Date.now();
  const cooldownActive = Boolean(repository.nextRetryAt && new Date(repository.nextRetryAt).getTime() > nowMs);
  const syncInProgress = syncing || repository.syncStatus === 'SYNCING';
  const manualRetryAllowed = !syncInProgress && !cooldownActive;
  const syncProgressLabel = syncInProgress
    ? repository.syncProgress || 'Synchronizing with GitHub...'
    : repository.syncStatus === 'FAILED'
    ? 'Paused after failure'
    : repository.syncStatus === 'SYNCED'
    ? 'Up to date'
    : 'Awaiting initial sync';
  const quotaAvailable = repository.rateLimitRemaining != null && repository.rateLimitLimit != null;
  const branches = (repository.branchesSummary || '')
    .split(',')
    .map((b) => b.trim())
    .filter(Boolean);

  return (
    <div className="space-y-6">
      <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
        <div>
          <Link to="/repositories" className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-500 hover:text-slate-800 mb-2">
            <ArrowLeft className="h-3.5 w-3.5" /> Back to Repositories
          </Link>
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-xl font-bold text-slate-900">{repository.fullName}</h2>
            <Badge value={repository.syncStatus} />
            <span
              className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-semibold ${
                repository.isPrivate ? 'bg-amber-50 text-amber-700' : 'bg-slate-100 text-slate-700'
              }`}
            >
              {repository.isPrivate ? <Lock className="h-3 w-3" /> : <Globe className="h-3 w-3" />}
              {repository.isPrivate ? 'Private' : 'Public'}
            </span>
            {repository.primaryLanguage && <Badge variant="indigo">{repository.primaryLanguage}</Badge>}
            <span className="px-2 py-0.5 rounded-full bg-slate-100 text-slate-600 text-[11px] font-medium">
              {repository.autoSyncEnabled === false ? 'Manual Sync' : 'Auto-Sync On'}
            </span>
            <a
              href={repository.repoUrl}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 text-xs font-medium text-slate-500 hover:text-indigo-600"
            >
              GitHub <ExternalLink className="h-3.5 w-3.5" />
            </a>
          </div>
          <p className="text-sm text-slate-600 mt-1">{repository.description || 'No description available.'}</p>
          <div className="flex flex-wrap items-center gap-4 mt-2.5 text-xs text-slate-500">
            <span>
              Owner: <strong className="text-slate-800">{repository.githubOwner || '—'}</strong>
            </span>
            <span>
              Default branch: <code className="font-mono text-slate-800">{repository.defaultBranch}</code>
            </span>
            <span className="inline-flex items-center gap-1">
              <GitBranch className="h-3.5 w-3.5 text-indigo-500" /> {repository.branchesCount || branches.length || 0} branches
            </span>
            <span className="inline-flex items-center gap-1">
              <Star className="h-3.5 w-3.5 text-amber-500" /> {repository.starsCount} stars
            </span>
            <span className="inline-flex items-center gap-1">
              <GitFork className="h-3.5 w-3.5 text-slate-400" /> {repository.forksCount} forks
            </span>
            <span>Last sync: {formatRelativeTime(repository.lastSyncedAt)}</span>
          </div>
          {branches.length > 0 && (
            <div className="flex flex-wrap items-center gap-1.5 mt-2">
              <span className="text-[11px] font-medium text-slate-500">Synced branches:</span>
              {branches.map((branch) => (
                <code
                  key={branch}
                  className="px-2 py-0.5 rounded bg-slate-100 text-slate-700 font-mono text-[11px]"
                >
                  {branch}
                </code>
              ))}
            </div>
          )}
        </div>

        <button
          type="button"
          disabled={!manualRetryAllowed}
          title={
            cooldownActive
              ? `Rate-limit cooldown active until ${formatDateTime(repository.nextRetryAt)}`
              : syncInProgress
              ? 'Synchronization already in progress'
              : 'Trigger GitHub synchronization'
          }
          onClick={handleSync}
          className={`inline-flex items-center gap-1.5 px-4 py-2 rounded-lg text-white text-xs font-semibold shadow-sm disabled:opacity-60 shrink-0 ${
            repository.syncStatus === 'FAILED' ? 'bg-rose-600 hover:bg-rose-700' : 'bg-indigo-600 hover:bg-indigo-700'
          }`}
        >
          <RefreshCw className={`h-3.5 w-3.5 ${syncInProgress ? 'animate-spin' : ''}`} />
          {syncInProgress
            ? 'Syncing with GitHub...'
            : cooldownActive
            ? `Retry ${formatCountdown(repository.nextRetryAt, nowMs)}`
            : repository.syncStatus === 'FAILED'
            ? 'Retry Sync'
            : 'Sync Now'}
        </button>
      </div>

      {/* Sync Diagnostics, Quota & Retry Eligibility */}
      <Card className="p-4">
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 text-xs">
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Sync Progress</p>
            <p className="mt-1 font-semibold text-slate-800">{syncProgressLabel}</p>
          </div>
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Last Successful Sync</p>
            <p className="mt-1 font-semibold text-slate-800">
              {repository.lastSyncedAt ? `${formatDateTime(repository.lastSyncedAt)} (${formatRelativeTime(repository.lastSyncedAt)})` : 'Never synced'}
            </p>
          </div>
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">GitHub API Quota</p>
            <p className="mt-1 font-semibold text-slate-800">
              {quotaAvailable ? `${repository.rateLimitRemaining} / ${repository.rateLimitLimit} remaining` : 'Not captured yet'}
            </p>
            {repository.rateLimitResetAt && (
              <p className="text-[11px] text-slate-500 mt-0.5">Resets {formatDateTime(repository.rateLimitResetAt)}</p>
            )}
          </div>
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">Manual Retry Availability</p>
            <p className={`mt-1 font-semibold ${manualRetryAllowed ? 'text-emerald-700' : 'text-amber-700'}`}>
              {syncInProgress
                ? 'Blocked (sync running)'
                : cooldownActive
                ? `Cooldown (${formatCountdown(repository.nextRetryAt, nowMs)})`
                : 'Ready'}
            </p>
            <p className="text-[11px] text-slate-500 mt-0.5">
              Next eligible retry: {cooldownActive ? formatDateTime(repository.nextRetryAt) : 'Available now'}
            </p>
          </div>
        </div>
      </Card>

      {repository.syncStatus === 'FAILED' && repository.syncError && (
        <div className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-800">
          <strong>Last synchronization failed:</strong> {repository.syncError}
        </div>
      )}

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-4">
        <StatCard label="Synced Commits" value={details.totalCommits} icon={GitCommit} accent="indigo" />
        <StatCard label="Pull Requests" value={details.totalPullRequests} subtext={`${details.openPullRequests} open · ${details.mergedPullRequests} merged`} icon={GitPullRequest} accent="violet" />
        <StatCard label="Open Issues (GitHub)" value={repository.openIssuesCount} subtext={`${details.trackedIssuesCount} tracked in DevPulse`} icon={Bug} accent="amber" />
        <StatCard label="Contributors" value={contributors.length} icon={Users} accent="emerald" />
      </div>

      {/* Tabs */}
      <div className="border-b border-slate-200 flex flex-wrap items-center gap-4 sm:gap-6">
        {[
          { key: 'commits', label: `Latest Commits (${commits.totalElements})`, icon: GitCommit },
          { key: 'prs', label: `Pull Requests (${prs.totalElements})`, icon: GitPullRequest },
          { key: 'issues', label: `Issues (${issues.totalElements})`, icon: Bug },
          { key: 'contributors', label: `Contributors (${contributors.length})`, icon: Users },
        ].map((t) => {
          const Icon = t.icon;
          const active = tab === t.key;
          return (
            <button
              key={t.key}
              type="button"
              onClick={() => setTab(t.key)}
              className={`inline-flex items-center gap-1.5 pb-3 text-xs font-semibold border-b-2 transition-colors ${
                active ? 'border-indigo-600 text-indigo-600' : 'border-transparent text-slate-500 hover:text-slate-800'
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              {t.label}
            </button>
          );
        })}
      </div>

      {tab === 'commits' && (
        <Card>
          <CardHeader title="Latest Commits" subtitle={`Branch ${repository.defaultBranch}`} />
          {commits.content.length === 0 ? (
            <EmptyState icon={GitCommit} title="No commits synced yet" description="Click Sync Now to fetch commit history from GitHub." />
          ) : (
            <>
              <div className="divide-y divide-slate-100">
                {commits.content.map((c) => (
                  <div key={c.id} className="px-5 py-3.5 flex items-start justify-between gap-4">
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900">{c.message.split('\n')[0]}</p>
                      <p className="text-xs text-slate-500 mt-0.5">
                        {c.authorName} {c.authorEmail ? `(${c.authorEmail})` : ''} · {formatDateTime(c.committedAt)}
                      </p>
                    </div>
                    <code className="text-xs font-mono px-2 py-0.5 bg-slate-100 text-slate-700 rounded shrink-0">
                      {c.commitSha.slice(0, 7)}
                    </code>
                  </div>
                ))}
              </div>
              <Pagination page={commits.page} totalPages={commits.totalPages} totalElements={commits.totalElements} onPageChange={handlePageChange} />
            </>
          )}
        </Card>
      )}

      {tab === 'prs' && (
        <Card>
          <CardHeader title="Pull Requests" />
          {prs.content.length === 0 ? (
            <EmptyState icon={GitPullRequest} title="No pull requests synced" />
          ) : (
            <>
              <div className="divide-y divide-slate-100">
                {prs.content.map((pr) => (
                  <div key={pr.id} className="px-5 py-3.5 flex items-center justify-between gap-4">
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900">
                        <span className="font-mono text-slate-500 mr-2">#{pr.prNumber}</span>
                        {pr.title}
                      </p>
                      <p className="text-xs text-slate-500 mt-0.5">
                        <code className="font-mono">{pr.sourceBranch}</code> → <code className="font-mono">{pr.targetBranch}</code>
                        {pr.authorUsername ? ` · @${pr.authorUsername}` : ''}
                      </p>
                    </div>
                    <Badge value={pr.state} />
                  </div>
                ))}
              </div>
              <Pagination page={prs.page} totalPages={prs.totalPages} totalElements={prs.totalElements} onPageChange={handlePageChange} />
            </>
          )}
        </Card>
      )}

      {tab === 'issues' && (
        <Card>
          <CardHeader title="Repository Issues" subtitle="Synchronized GitHub issues and DevPulse bug reports" />
          {issues.content.length === 0 ? (
            <EmptyState icon={Bug} title="No issues linked to this repository" />
          ) : (
            <>
              <div className="divide-y divide-slate-100">
                {issues.content.map((iss) => (
                  <div key={iss.id} className="px-5 py-3.5 flex items-center justify-between gap-4">
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-indigo-600">{iss.issueKey}</span>
                        <span className="text-sm font-medium text-slate-900 truncate">{iss.title}</span>
                        {iss.externalUrl && (
                          <a href={iss.externalUrl} target="_blank" rel="noreferrer" className="text-slate-400 hover:text-indigo-600">
                            <ExternalLink className="h-3.5 w-3.5" />
                          </a>
                        )}
                      </div>
                      <p className="text-xs text-slate-500 mt-0.5">
                        Type: {iss.issueType} · Assignee: {iss.assigneeUsername || 'Unassigned'}
                      </p>
                    </div>
                    <div className="flex items-center gap-1.5 shrink-0">
                      <Badge value={iss.priority} />
                      <Badge value={iss.status} />
                    </div>
                  </div>
                ))}
              </div>
              <Pagination page={issues.page} totalPages={issues.totalPages} totalElements={issues.totalElements} onPageChange={handlePageChange} />
            </>
          )}
        </Card>
      )}

      {tab === 'contributors' && (
        <Card>
          <CardHeader title="Repository Contributors" subtitle="Aggregated commit and PR contributions" />
          {contributors.length === 0 ? (
            <EmptyState icon={GitBranch} title="No contributors recorded yet" />
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse">
                <thead>
                  <tr className="border-b border-slate-100 text-[11px] font-semibold uppercase tracking-wider text-slate-500 bg-slate-50/70">
                    <th className="px-5 py-3">Contributor</th>
                    <th className="px-5 py-3">Commits</th>
                    <th className="px-5 py-3">Pull Requests</th>
                    <th className="px-5 py-3">Merged PRs</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100 text-sm">
                  {contributors.map((c, idx) => (
                    <tr key={`${c.authorName}-${idx}`} className="hover:bg-slate-50">
                      <td className="px-5 py-3">
                        <p className="font-medium text-slate-900">{c.authorName}</p>
                        <p className="text-xs text-slate-500">{c.username ? `@${c.username}` : c.authorEmail || 'External Git contributor'}</p>
                      </td>
                      <td className="px-5 py-3 tabular-nums font-medium text-slate-800">{c.commitCount}</td>
                      <td className="px-5 py-3 tabular-nums text-slate-600">{c.pullRequestCount}</td>
                      <td className="px-5 py-3 tabular-nums text-emerald-700 font-medium">{c.mergedPullRequestCount}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </Card>
      )}
    </div>
  );
}
