import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { Bell, Check, CheckCheck, ExternalLink, Trash2 } from 'lucide-react';
import { notificationApi } from '../../api/services';
import { getErrorMessage } from '../../api/axiosClient';
import { useAuth } from '../../context/AuthContext';
import { useToast } from '../../context/ToastContext';
import Badge from '../common/Badge';
import { formatRelativeTime } from '../../utils/formatters';

const FILTER_TABS = [
  { key: 'ALL', label: 'All', readParam: undefined },
  { key: 'UNREAD', label: 'Unread', readParam: false },
  { key: 'READ', label: 'Read', readParam: true },
];

export default function NotificationBell() {
  const { user } = useAuth();
  const navigate = useNavigate();
  const toast = useToast();
  const containerRef = useRef(null);

  const [open, setOpen] = useState(false);
  const [filter, setFilter] = useState('ALL');
  const [unreadCount, setUnreadCount] = useState(0);
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const loadUnreadCount = useCallback(async () => {
    if (!user?.id) {
      setUnreadCount(0);
      return;
    }
    try {
      const res = await notificationApi.getUnreadCount();
      setUnreadCount(res?.unreadCount ?? 0);
    } catch {
      // Ignore background badge poll errors cleanly
    }
  }, [user?.id]);

  const loadList = useCallback(async () => {
    if (!user?.id) return;
    setLoading(true);
    setError('');
    try {
      const activeTab = FILTER_TABS.find((t) => t.key === filter) || FILTER_TABS[0];
      const res = await notificationApi.list({
        page: 0,
        size: 8,
        read: activeTab.readParam,
      });
      setItems(res?.content || []);
    } catch (err) {
      setError(getErrorMessage(err, 'Failed to load notifications'));
    } finally {
      setLoading(false);
    }
  }, [user?.id, filter]);

  useEffect(() => {
    loadUnreadCount();
    const interval = setInterval(loadUnreadCount, 45000);
    const onChanged = () => {
      loadUnreadCount();
      if (open) loadList();
    };
    window.addEventListener('devpulse:notifications-changed', onChanged);
    return () => {
      clearInterval(interval);
      window.removeEventListener('devpulse:notifications-changed', onChanged);
    };
  }, [loadUnreadCount, loadList, open]);

  useEffect(() => {
    if (open) {
      loadList();
    }
  }, [open, loadList]);

  useEffect(() => {
    const handleOutside = (e) => {
      if (containerRef.current && !containerRef.current.contains(e.target)) {
        setOpen(false);
      }
    };
    if (open) {
      document.addEventListener('mousedown', handleOutside);
    }
    return () => document.removeEventListener('mousedown', handleOutside);
  }, [open]);

  const handleMarkRead = async (id) => {
    try {
      await notificationApi.markAsRead(id);
      window.dispatchEvent(new Event('devpulse:notifications-changed'));
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to mark notification as read'));
    }
  };

  const handleMarkAllRead = async () => {
    try {
      await notificationApi.markAllAsRead();
      window.dispatchEvent(new Event('devpulse:notifications-changed'));
      toast.success('All notifications marked as read');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to mark all as read'));
    }
  };

  const handleDismiss = async (id) => {
    try {
      await notificationApi.dismiss(id);
      window.dispatchEvent(new Event('devpulse:notifications-changed'));
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to dismiss notification'));
    }
  };

  const handleOpenAction = async (item) => {
    if (!item.read) {
      await handleMarkRead(item.id);
    }
    setOpen(false);
    if (item.actionUrl) {
      navigate(item.actionUrl);
    }
  };

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        aria-label="Notifications"
        onClick={() => setOpen((prev) => !prev)}
        className="relative p-2 rounded-lg text-slate-600 hover:text-slate-900 hover:bg-slate-100 transition-colors"
      >
        <Bell className="h-4 w-4" />
        {unreadCount > 0 && (
          <span
            data-testid="unread-notification-badge"
            className="absolute -top-0.5 -right-0.5 min-w-[18px] h-[18px] px-1 rounded-full bg-rose-600 text-white text-[10px] font-bold flex items-center justify-center leading-none"
          >
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="Notifications panel"
          className="absolute right-0 mt-2 w-80 sm:w-96 rounded-xl bg-white border border-slate-200 shadow-xl z-50 overflow-hidden"
        >
          <div className="px-4 py-3 border-b border-slate-100 flex items-center justify-between gap-2">
            <div className="flex items-center gap-2">
              <h3 className="text-sm font-semibold text-slate-900">Notifications</h3>
              {unreadCount > 0 && (
                <span className="px-1.5 py-0.5 rounded-full bg-rose-50 text-rose-700 text-[11px] font-semibold">
                  {unreadCount} unread
                </span>
              )}
            </div>
            {unreadCount > 0 && (
              <button
                type="button"
                onClick={handleMarkAllRead}
                className="inline-flex items-center gap-1 text-xs font-medium text-indigo-600 hover:text-indigo-800"
              >
                <CheckCheck className="h-3.5 w-3.5" />
                Mark all read
              </button>
            )}
          </div>

          <div className="px-3 py-2 border-b border-slate-100 bg-slate-50/70 flex items-center gap-1">
            {FILTER_TABS.map((tab) => (
              <button
                key={tab.key}
                type="button"
                onClick={() => setFilter(tab.key)}
                className={`px-2.5 py-1 rounded-md text-xs font-medium transition-colors ${
                  filter === tab.key
                    ? 'bg-white text-indigo-700 shadow-sm border border-slate-200/80'
                    : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                {tab.label}
              </button>
            ))}
          </div>

          <div className="max-h-96 overflow-y-auto divide-y divide-slate-100">
            {loading && (
              <p className="py-8 text-center text-xs text-slate-500">Loading notifications...</p>
            )}
            {!loading && error && (
              <p className="p-4 text-xs text-rose-600">{error}</p>
            )}
            {!loading && !error && items.length === 0 && (
              <p className="py-8 text-center text-xs text-slate-500">No notifications in this view.</p>
            )}
            {!loading &&
              !error &&
              items.map((item) => (
                <div
                  key={item.id}
                  className={`px-4 py-3 transition-colors ${item.read ? 'bg-white' : 'bg-indigo-50/40'}`}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1.5 flex-wrap">
                        {!item.read && (
                          <span
                            title="Unread"
                            className="h-2 w-2 rounded-full bg-indigo-600 shrink-0"
                          />
                        )}
                        <p className="text-xs font-semibold text-slate-900 truncate">{item.title}</p>
                        <Badge value={item.severity} className="text-[10px] py-0" />
                      </div>
                      <p className="text-xs text-slate-600 mt-1 line-clamp-2">{item.message}</p>
                      <div className="flex items-center gap-2 mt-1.5 text-[11px] text-slate-400">
                        {item.projectKey && <span className="font-mono text-slate-500">{item.projectKey}</span>}
                        <span>{formatRelativeTime(item.createdAt)}</span>
                      </div>
                    </div>

                    <div className="flex items-center gap-1 shrink-0">
                      {!item.read && (
                        <button
                          type="button"
                          title="Mark as read"
                          aria-label={`Mark notification ${item.id} as read`}
                          onClick={() => handleMarkRead(item.id)}
                          className="p-1 rounded text-slate-400 hover:text-emerald-600 hover:bg-emerald-50"
                        >
                          <Check className="h-3.5 w-3.5" />
                        </button>
                      )}
                      {item.actionUrl && (
                        <button
                          type="button"
                          title="Open item"
                          onClick={() => handleOpenAction(item)}
                          className="p-1 rounded text-slate-400 hover:text-indigo-600 hover:bg-indigo-50"
                        >
                          <ExternalLink className="h-3.5 w-3.5" />
                        </button>
                      )}
                      <button
                        type="button"
                        title="Dismiss"
                        aria-label={`Dismiss notification ${item.id}`}
                        onClick={() => handleDismiss(item.id)}
                        className="p-1 rounded text-slate-400 hover:text-rose-600 hover:bg-rose-50"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                </div>
              ))}
          </div>

          <div className="px-4 py-2.5 border-t border-slate-100 bg-slate-50 flex items-center justify-between">
            <Link
              to="/notifications"
              onClick={() => setOpen(false)}
              className="text-xs font-semibold text-indigo-600 hover:text-indigo-800"
            >
              Open Notification Center →
            </Link>
            <button
              type="button"
              onClick={() => setOpen(false)}
              className="text-xs text-slate-500 hover:text-slate-700"
            >
              Close
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
