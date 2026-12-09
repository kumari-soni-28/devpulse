import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { Bell, Check, CheckCheck, ExternalLink, MailOpen, Trash2 } from 'lucide-react';
import { notificationApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader, EmptyState, ErrorBanner, StatCard } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import Badge from '../components/common/Badge';
import Pagination from '../components/common/Pagination';
import { formatDateTime, formatRelativeTime } from '../utils/formatters';

const STATUS_TABS = [
  { key: 'ALL', label: 'All', readParam: undefined },
  { key: 'UNREAD', label: 'Unread', readParam: false },
  { key: 'READ', label: 'Read', readParam: true },
];

const NOTIFICATION_TYPES = [
  '',
  'PR_REVIEW_REQUIRED',
  'TASK_OVERDUE',
  'TASK_ASSIGNED',
  'TASK_UPDATED',
  'QUALITY_GATE_FAILED',
  'PROJECT_UPDATE',
  'SPRINT_UPDATE',
];

export default function NotificationsPage() {
  const toast = useToast();

  const [data, setData] = useState({ content: [], page: 0, totalPages: 0, totalElements: 0 });
  const [unreadCount, setUnreadCount] = useState(0);
  const [filterTab, setFilterTab] = useState('ALL');
  const [typeFilter, setTypeFilter] = useState('');
  const [includeDismissed, setIncludeDismissed] = useState(false);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const loadNotifications = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const selected = STATUS_TABS.find((t) => t.key === filterTab) || STATUS_TABS[0];
      const [listRes, countRes] = await Promise.all([
        notificationApi.list({
          page,
          size: 15,
          read: selected.readParam,
          type: typeFilter || undefined,
          includeDismissed,
        }),
        notificationApi.getUnreadCount(),
      ]);
      setData(listRes);
      setUnreadCount(countRes?.unreadCount ?? 0);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load notification center'));
    } finally {
      setLoading(false);
    }
  }, [page, filterTab, typeFilter, includeDismissed]);

  useEffect(() => {
    loadNotifications();
  }, [loadNotifications]);

  const notifySync = () => window.dispatchEvent(new Event('devpulse:notifications-changed'));

  const handleMarkRead = async (id) => {
    try {
      await notificationApi.markAsRead(id);
      notifySync();
      await loadNotifications();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to mark notification as read'));
    }
  };

  const handleMarkAllRead = async () => {
    try {
      const res = await notificationApi.markAllAsRead();
      notifySync();
      toast.success(`Marked ${res?.updatedCount ?? 0} notifications as read`);
      await loadNotifications();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to mark all as read'));
    }
  };

  const handleDismiss = async (id) => {
    try {
      await notificationApi.dismiss(id);
      notifySync();
      toast.success('Notification dismissed');
      await loadNotifications();
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to dismiss notification'));
    }
  };

  const alertsInView = (data.content || []).filter(
    (n) => n.severity === 'CRITICAL' || n.severity === 'WARNING'
  ).length;

  return (
    <div className="space-y-5">
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold text-slate-900">Notification Center</h2>
          <p className="text-xs text-slate-500">
            Role-aware alerts for PR reviews, overdue tasks, task assignments, quality gates, and sprint updates
          </p>
        </div>
        <button
          type="button"
          onClick={handleMarkAllRead}
          disabled={unreadCount === 0}
          className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 disabled:opacity-50 text-white text-xs font-semibold shadow-sm self-start"
        >
          <CheckCheck className="h-3.5 w-3.5" />
          Mark All Read
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <StatCard
          label="Unread Notifications"
          value={unreadCount}
          subtext="Awaiting your review"
          icon={Bell}
          accent="rose"
        />
        <StatCard
          label="Matching History"
          value={data.totalElements || 0}
          subtext={includeDismissed ? 'Includes dismissed history' : 'Active notifications'}
          icon={MailOpen}
          accent="indigo"
        />
        <StatCard
          label="High-Priority Alerts (Page)"
          value={alertsInView}
          subtext="Warnings & critical gates"
          icon={Bell}
          accent="amber"
        />
      </div>

      <Card className="p-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="inline-flex rounded-lg border border-slate-200 bg-slate-50 p-0.5">
            {STATUS_TABS.map((tab) => (
              <button
                key={tab.key}
                type="button"
                onClick={() => {
                  setFilterTab(tab.key);
                  setPage(0);
                }}
                className={`px-3 py-1.5 rounded-md text-xs font-semibold transition-colors ${
                  filterTab === tab.key
                    ? 'bg-white text-indigo-700 shadow-sm'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <select
              aria-label="Filter by notification type"
              value={typeFilter}
              onChange={(e) => {
                setTypeFilter(e.target.value);
                setPage(0);
              }}
              className="px-3 py-2 text-xs border border-slate-300 rounded-lg bg-white"
            >
              <option value="">All Types</option>
              {NOTIFICATION_TYPES.filter(Boolean).map((type) => (
                <option key={type} value={type}>
                  {type.replace(/_/g, ' ')}
                </option>
              ))}
            </select>

            <label className="inline-flex items-center gap-2 text-xs text-slate-700 cursor-pointer">
              <input
                type="checkbox"
                checked={includeDismissed}
                onChange={(e) => {
                  setIncludeDismissed(e.target.checked);
                  setPage(0);
                }}
                className="rounded border-slate-300 text-indigo-600"
              />
              Show dismissed history
            </label>
          </div>
        </div>
      </Card>

      <ErrorBanner message={error} onRetry={loadNotifications} />

      <Card>
        <CardHeader
          title="Notifications & History"
          subtitle={`Showing ${(data.content || []).length} of ${data.totalElements || 0} entries`}
        />
        {loading ? (
          <SectionLoader label="Loading notifications..." />
        ) : (data.content || []).length === 0 ? (
          <EmptyState
            icon={Bell}
            title="No notifications found"
            description="Notifications triggered by PR reviews, task assignments, overdue tasks, and quality gates appear here."
          />
        ) : (
          <div className="divide-y divide-slate-100">
            {data.content.map((item) => (
              <div
                key={item.id}
                className={`px-5 py-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3 ${
                  item.read ? 'bg-white' : 'bg-indigo-50/35'
                }`}
              >
                <div className="min-w-0 flex-1 space-y-1">
                  <div className="flex items-center gap-2 flex-wrap">
                    <span
                      className={`h-2 w-2 rounded-full shrink-0 ${
                        item.read ? 'bg-slate-300' : 'bg-indigo-600'
                      }`}
                      title={item.read ? 'Read' : 'Unread'}
                    />
                    <span className="text-sm font-semibold text-slate-900">{item.title}</span>
                    <Badge value={item.type} />
                    <Badge value={item.severity} />
                    {item.dismissed && <Badge variant="neutral">DISMISSED</Badge>}
                  </div>
                  <p className="text-xs text-slate-600">{item.message}</p>
                  <div className="flex items-center gap-3 text-[11px] text-slate-400">
                    {item.projectKey && (
                      <span className="font-mono font-medium text-slate-600">{item.projectKey}</span>
                    )}
                    <span>{formatRelativeTime(item.createdAt)}</span>
                    <span>{formatDateTime(item.createdAt)}</span>
                    {item.read && item.readAt && <span>Read {formatRelativeTime(item.readAt)}</span>}
                  </div>
                </div>

                <div className="flex items-center gap-2 shrink-0">
                  {!item.read && !item.dismissed && (
                    <button
                      type="button"
                      onClick={() => handleMarkRead(item.id)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 hover:bg-emerald-50 hover:text-emerald-700 text-xs font-medium text-slate-700"
                    >
                      <Check className="h-3.5 w-3.5" />
                      Mark Read
                    </button>
                  )}
                  {item.actionUrl && (
                    <Link
                      to={item.actionUrl}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 hover:bg-indigo-50 hover:text-indigo-700 text-xs font-medium text-slate-700"
                    >
                      <ExternalLink className="h-3.5 w-3.5" />
                      Open
                    </Link>
                  )}
                  {!item.dismissed && (
                    <button
                      type="button"
                      onClick={() => handleDismiss(item.id)}
                      className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 hover:bg-rose-50 hover:text-rose-700 text-xs font-medium text-slate-700"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                      Dismiss
                    </button>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
        <Pagination
          page={data.page}
          totalPages={data.totalPages}
          totalElements={data.totalElements}
          onPageChange={setPage}
        />
      </Card>
    </div>
  );
}
