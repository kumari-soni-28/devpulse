import { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  Eye,
  Lock,
  Search,
  ShieldAlert,
  ShieldCheck,
} from 'lucide-react';
import {
  Area,
  AreaChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { securityApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Modal from '../components/common/Modal';
import Pagination from '../components/common/Pagination';
import { formatDateTime } from '../utils/formatters';

const EVENT_TYPES = [
  '',
  'LOGIN_SUCCESS',
  'LOGIN_FAILURE',
  'LOGOUT',
  'LOGIN_RATE_LIMITED',
  'SUSPICIOUS_ACTIVITY',
  'UNAUTHORIZED_ACCESS',
  'ROLE_CHANGED',
  'USER_STATUS_CHANGED',
  'PASSWORD_CHANGED',
  'CONFIG_CHANGED',
  'ADMIN_ACTION',
  'USER_REGISTERED',
];

const SEVERITIES = ['', 'INFO', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];

const SEVERITY_BADGE = {
  INFO: 'neutral',
  LOW: 'info',
  MEDIUM: 'indigo',
  HIGH: 'warning',
  CRITICAL: 'danger',
};

const ALERT_STATUS_BADGE = {
  OPEN: 'danger',
  ACKNOWLEDGED: 'warning',
  RESOLVED: 'success',
};

export default function SecurityMonitoringPage() {
  const toast = useToast();
  const [overview, setOverview] = useState(null);
  const [alerts, setAlerts] = useState([]);
  const [events, setEvents] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [page, setPage] = useState(0);

  const [eventType, setEventType] = useState('');
  const [severity, setSeverity] = useState('');
  const [startDate, setStartDate] = useState('');
  const [endDate, setEndDate] = useState('');
  const [search, setSearch] = useState('');

  const [selectedEvent, setSelectedEvent] = useState(null);
  const [updatingAlertId, setUpdatingAlertId] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadData = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const eventParams = {
        page,
        size: 15,
        ...(eventType ? { eventType } : {}),
        ...(severity ? { severity } : {}),
        ...(startDate ? { startDate } : {}),
        ...(endDate ? { endDate } : {}),
        ...(search.trim() ? { search: search.trim() } : {}),
      };
      const [overviewRes, alertsRes, eventsRes] = await Promise.all([
        securityApi.getOverview({ days: 14 }),
        securityApi.getAlerts({ page: 0, size: 15 }),
        securityApi.getEvents(eventParams),
      ]);
      setOverview(overviewRes);
      setAlerts(alertsRes.content || []);
      setEvents(eventsRes);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load security monitoring telemetry'));
    } finally {
      setLoading(false);
    }
  }, [page, eventType, severity, startDate, endDate, search]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleAlertStatus = async (alertId, status) => {
    setUpdatingAlertId(alertId);
    try {
      await securityApi.updateAlertStatus(alertId, status);
      toast.success(`Security alert marked as ${status.toLowerCase()}`);
      loadData();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update security alert'));
    } finally {
      setUpdatingAlertId(null);
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Security Monitoring & Audit</h2>
          <p className="text-xs text-slate-500">
            Immutable authentication telemetry, repeated failed-login burst detection, and administrative audit events (ADMIN only).
          </p>
        </div>
        {overview && (
          <Badge variant="indigo">
            <Lock className="h-3 w-3 mr-1" />
            Alert rule: {overview.failedLoginAlertThreshold} failures / {overview.failedLoginWindowSeconds}s · Retention {overview.retentionDays}d
          </Badge>
        )}
      </div>

      <ErrorBanner message={error} onRetry={loadData} />

      {loading && !overview ? (
        <SectionLoader label="Loading security telemetry..." />
      ) : (
        <>
          {/* Summary KPI Cards */}
          {overview && (
            <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-5 gap-3">
              <SummaryCard label="Events (24h)" value={overview.totalEventsLast24h} tone="slate" />
              <SummaryCard label="Successful Logins (24h)" value={overview.successfulLoginsLast24h} tone="emerald" />
              <SummaryCard label="Failed Logins (24h)" value={overview.failedLoginsLast24h} tone="amber" />
              <SummaryCard label="Open Security Alerts" value={overview.openAlertsCount} tone="rose" />
              <SummaryCard label="Admin & Config Changes (7d)" value={overview.adminAndConfigChangesLast7d} tone="indigo" />
            </div>
          )}

          {/* Failed Login & Security Event Trends */}
          {overview && (
            <Card>
              <CardHeader
                title="14-Day Authentication & Security Trend"
                subtitle="Daily volume of successful logins, failed attempts, suspicious bursts, and admin/config updates"
              />
              <div className="p-4 h-64">
                {overview.trendSeries?.length > 0 ? (
                  <ResponsiveContainer width="100%" height="100%">
                    <AreaChart data={overview.trendSeries}>
                      <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                      <XAxis dataKey="date" tick={{ fontSize: 11 }} />
                      <YAxis allowDecimals={false} tick={{ fontSize: 11 }} />
                      <Tooltip />
                      <Legend wrapperStyle={{ fontSize: 11 }} />
                      <Area type="monotone" dataKey="successfulLogins" name="Logins" stroke="#10b981" fill="#d1fae5" />
                      <Area type="monotone" dataKey="failedLogins" name="Failed Logins" stroke="#f59e0b" fill="#fef3c7" />
                      <Area type="monotone" dataKey="suspiciousOrBlocked" name="Suspicious / Blocked" stroke="#e11d48" fill="#ffe4e6" />
                      <Area type="monotone" dataKey="adminOrConfigChanges" name="Admin / Config" stroke="#4f46e5" fill="#e0e7ff" />
                    </AreaChart>
                  </ResponsiveContainer>
                ) : (
                  <EmptyState icon={Activity} title="No trend points yet" description="Authentication and audit events populate this timeline." />
                )}
              </div>
            </Card>
          )}

          {/* Suspicious Activity Alerts */}
          <Card>
            <CardHeader
              title="Suspicious Activity Alerts"
              subtitle="Deduplicated incident alerts with preserved detection evidence (non-blocking review)"
            />
            {alerts.length === 0 ? (
              <EmptyState
                icon={ShieldCheck}
                title="No suspicious security alerts"
                description="Repeated failed login bursts or brute-force rate limit events appear here."
              />
            ) : (
              <div className="divide-y divide-slate-100">
                {alerts.map((alert) => (
                  <div key={alert.id} className="p-4 flex flex-col lg:flex-row lg:items-center justify-between gap-3">
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge variant={SEVERITY_BADGE[alert.severity] || 'warning'}>{alert.severity}</Badge>
                        <Badge variant={ALERT_STATUS_BADGE[alert.status] || 'neutral'}>{alert.status}</Badge>
                        <span className="text-xs font-semibold text-slate-900">{alert.title}</span>
                      </div>
                      <p className="text-xs text-slate-600">{alert.description}</p>
                      <p className="text-[11px] text-slate-400">
                        IP: {alert.sourceIp || 'unknown'} · Target: {alert.targetIdentifier || '-'} · Attempts: {alert.attemptCount} · Detected {formatDateTime(alert.detectedAt)}
                      </p>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      {alert.status === 'OPEN' && (
                        <button
                          type="button"
                          disabled={updatingAlertId === alert.id}
                          onClick={() => handleAlertStatus(alert.id, 'ACKNOWLEDGED')}
                          className="px-3 py-1.5 rounded-lg text-xs font-semibold border border-amber-200 bg-amber-50 text-amber-800 hover:bg-amber-100"
                        >
                          Acknowledge
                        </button>
                      )}
                      {alert.status !== 'RESOLVED' && (
                        <button
                          type="button"
                          disabled={updatingAlertId === alert.id}
                          onClick={() => handleAlertStatus(alert.id, 'RESOLVED')}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-semibold border border-emerald-200 bg-emerald-50 text-emerald-700 hover:bg-emerald-100"
                        >
                          <CheckCircle2 className="h-3.5 w-3.5" />
                          Resolve
                        </button>
                      )}
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>

          {/* Immutable Event History */}
          <Card>
            <CardHeader
              title="Immutable Security Audit Log"
              subtitle={`${events.totalElements} recorded events (append-only, secrets excluded)`}
            />
            <div className="p-4 border-b border-slate-100 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-5 gap-2.5">
              <div className="relative">
                <Search className="h-3.5 w-3.5 text-slate-400 absolute left-2.5 top-2.5" />
                <input
                  type="text"
                  aria-label="Search events"
                  placeholder="Search user, IP, resource..."
                  value={search}
                  onChange={(e) => {
                    setPage(0);
                    setSearch(e.target.value);
                  }}
                  className="w-full pl-8 pr-3 py-1.5 text-xs border border-slate-200 rounded-lg"
                />
              </div>
              <select
                aria-label="Filter by event type"
                value={eventType}
                onChange={(e) => {
                  setPage(0);
                  setEventType(e.target.value);
                }}
                className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-lg bg-white"
              >
                <option value="">All Event Types</option>
                {EVENT_TYPES.filter(Boolean).map((t) => (
                  <option key={t} value={t}>
                    {t.replace(/_/g, ' ')}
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
                className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-lg bg-white"
              >
                <option value="">All Severities</option>
                {SEVERITIES.filter(Boolean).map((s) => (
                  <option key={s} value={s}>
                    {s}
                  </option>
                ))}
              </select>
              <input
                type="date"
                aria-label="Start date"
                value={startDate}
                onChange={(e) => {
                  setPage(0);
                  setStartDate(e.target.value);
                }}
                className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-lg"
              />
              <input
                type="date"
                aria-label="End date"
                value={endDate}
                onChange={(e) => {
                  setPage(0);
                  setEndDate(e.target.value);
                }}
                className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-lg"
              />
            </div>

            {events.content.length === 0 ? (
              <EmptyState
                icon={ShieldAlert}
                title="No security events match these filters"
                description="Adjust event type, severity, or date range filters."
              />
            ) : (
              <>
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-slate-50 text-slate-500 uppercase text-[10px]">
                      <tr>
                        <th className="px-4 py-2.5">Timestamp</th>
                        <th className="px-4 py-2.5">Type</th>
                        <th className="px-4 py-2.5">Severity</th>
                        <th className="px-4 py-2.5">Actor</th>
                        <th className="px-4 py-2.5">Source IP</th>
                        <th className="px-4 py-2.5">Outcome</th>
                        <th className="px-4 py-2.5">Summary</th>
                        <th className="px-4 py-2.5 text-right">Details</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {events.content.map((ev) => (
                        <tr key={ev.id} className="hover:bg-slate-50/70">
                          <td className="px-4 py-2.5 whitespace-nowrap text-slate-500">
                            {formatDateTime(ev.occurredAt)}
                          </td>
                          <td className="px-4 py-2.5 font-medium text-slate-800 whitespace-nowrap">
                            {ev.eventType.replace(/_/g, ' ')}
                          </td>
                          <td className="px-4 py-2.5">
                            <Badge variant={SEVERITY_BADGE[ev.severity] || 'neutral'}>{ev.severity}</Badge>
                          </td>
                          <td className="px-4 py-2.5 text-slate-700">{ev.actorUsername || 'anonymous'}</td>
                          <td className="px-4 py-2.5 font-mono text-[11px] text-slate-500">{ev.sourceIp || '-'}</td>
                          <td className="px-4 py-2.5">
                            <Badge variant={ev.outcome === 'SUCCESS' ? 'success' : ev.outcome === 'BLOCKED' || ev.outcome === 'FAILURE' ? 'danger' : 'warning'}>
                              {ev.outcome}
                            </Badge>
                          </td>
                          <td className="px-4 py-2.5 text-slate-700 max-w-xs truncate">{ev.summary}</td>
                          <td className="px-4 py-2.5 text-right">
                            <button
                              type="button"
                              onClick={() => setSelectedEvent(ev)}
                              className="inline-flex items-center gap-1 text-indigo-600 hover:text-indigo-800 font-semibold"
                            >
                              <Eye className="h-3.5 w-3.5" />
                              Inspect
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
                <Pagination
                  page={events.page}
                  totalPages={events.totalPages}
                  totalElements={events.totalElements}
                  onPageChange={setPage}
                />
              </>
            )}
          </Card>
        </>
      )}

      {/* Event Details Modal */}
      <Modal
        open={Boolean(selectedEvent)}
        onClose={() => setSelectedEvent(null)}
        title={selectedEvent ? `Security Event #${selectedEvent.id}` : 'Event Details'}
      >
        {selectedEvent && (
          <div className="space-y-3 text-xs">
            <div className="grid grid-cols-2 gap-2.5 bg-slate-50 p-3 rounded-lg border border-slate-200/70">
              <div>
                <p className="text-slate-500">Event Type</p>
                <p className="font-semibold text-slate-900">{selectedEvent.eventType}</p>
              </div>
              <div>
                <p className="text-slate-500">Severity</p>
                <Badge variant={SEVERITY_BADGE[selectedEvent.severity] || 'neutral'}>{selectedEvent.severity}</Badge>
              </div>
              <div>
                <p className="text-slate-500">Actor</p>
                <p className="font-semibold text-slate-900">{selectedEvent.actorUsername || 'anonymous'}</p>
              </div>
              <div>
                <p className="text-slate-500">Source IP</p>
                <p className="font-mono text-slate-800">{selectedEvent.sourceIp || 'N/A'}</p>
              </div>
              <div>
                <p className="text-slate-500">Target Resource</p>
                <p className="font-mono text-slate-800 break-all">{selectedEvent.targetResource || '-'}</p>
              </div>
              <div>
                <p className="text-slate-500">Timestamp</p>
                <p className="text-slate-800">{formatDateTime(selectedEvent.occurredAt)}</p>
              </div>
            </div>
            <div>
              <p className="font-semibold text-slate-700 mb-1">Summary</p>
              <p className="p-2.5 rounded-lg bg-white border border-slate-200 text-slate-800">{selectedEvent.summary}</p>
            </div>
            {selectedEvent.metadataJson && (
              <div>
                <p className="font-semibold text-slate-700 mb-1">Sanitized Metadata</p>
                <pre className="p-2.5 rounded-lg bg-slate-900 text-slate-100 text-[11px] overflow-x-auto">
                  {selectedEvent.metadataJson}
                </pre>
              </div>
            )}
          </div>
        )}
      </Modal>
    </div>
  );
}

function SummaryCard({ label, value, tone }) {
  const toneClasses = {
    slate: 'bg-slate-50 border-slate-200 text-slate-900',
    emerald: 'bg-emerald-50/70 border-emerald-200 text-emerald-900',
    amber: 'bg-amber-50/70 border-amber-200 text-amber-900',
    rose: 'bg-rose-50/70 border-rose-200 text-rose-900',
    indigo: 'bg-indigo-50/70 border-indigo-200 text-indigo-900',
  };
  return (
    <div className={`p-3.5 rounded-xl border ${toneClasses[tone] || toneClasses.slate}`}>
      <p className="text-[11px] font-medium opacity-75">{label}</p>
      <p className="text-xl font-bold tabular-nums mt-1">{value ?? 0}</p>
    </div>
  );
}
