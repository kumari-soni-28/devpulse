import { useCallback, useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import {
  Activity,
  BarChart3,
  Bell,
  Bot,
  Bug,
  CheckSquare,
  Clock,
  FileBarChart2,
  FileWarning,
  Flag,
  FolderGit2,
  GitBranch,
  Github,
  LayoutDashboard,
  LogOut,
  Menu,
  Settings,
  Shield,
  ShieldAlert,
  ShieldCheck,
  SlidersHorizontal,
  User as UserIcon,
  UserCheck,
  Users,
  X,
} from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { githubApi } from '../../api/services';
import Badge from '../common/Badge';
import NotificationBell from './NotificationBell';

const NAV_GROUPS = [
  {
    label: 'Workspace',
    items: [
      { to: '/dashboard', label: 'Dashboard', icon: LayoutDashboard },
      { to: '/projects', label: 'Projects', icon: FolderGit2 },
      { to: '/repositories', label: 'Repositories', icon: GitBranch },
    ],
  },
  {
    label: 'Engineering',
    items: [
      { to: '/issues', label: 'Issues & Bugs', icon: Bug },
      { to: '/tasks', label: 'Tasks', icon: CheckSquare },
      { to: '/sprints', label: 'Sprints', icon: Flag },
      { to: '/workload', label: 'Team Workload', icon: Activity },
      { to: '/developers', label: 'Developers', icon: Users },
      { to: '/team', label: 'Team Management', icon: UserCheck },
    ],
  },
  {
    label: 'Intelligence',
    items: [
      { to: '/analytics', label: 'Analytics', icon: BarChart3 },
      { to: '/ai-reviews', label: 'AI Code Review', icon: Bot },
      { to: '/reports', label: 'Reports', icon: FileBarChart2 },
    ],
  },
  {
    label: 'Code Quality',
    items: [
      { to: '/quality', label: 'Quality Dashboard', icon: ShieldCheck },
      { to: '/quality/issues', label: 'Code Issues', icon: FileWarning },
      { to: '/quality/debt', label: 'Technical Debt', icon: Clock },
      { to: '/quality/settings', label: 'Quality Settings', icon: SlidersHorizontal },
    ],
  },
  {
    label: 'Account',
    items: [
      { to: '/admin/users', label: 'User Management', icon: Shield, roles: ['ADMIN'] },
      { to: '/security', label: 'Security Monitor', icon: ShieldAlert, roles: ['ADMIN'] },
      { to: '/notifications', label: 'Notifications', icon: Bell },
      { to: '/profile', label: 'Profile', icon: UserIcon },
      { to: '/settings', label: 'Settings', icon: Settings },
    ],
  },
];

const ROUTE_TITLES = {
  '/dashboard': 'Engineering Overview',
  '/projects': 'Projects',
  '/repositories': 'Repositories',
  '/issues': 'Issues & Bugs',
  '/tasks': 'Tasks & Deadlines',
  '/sprints': 'Agile Sprints',
  '/workload': 'Team Workload Distribution',
  '/notifications': 'Notification Center',
  '/developers': 'Developers',
  '/team': 'Team Management',
  '/admin/users': 'User Management',
  '/analytics': 'Developer Analytics',
  '/ai-reviews': 'AI Code Review Assistant',
  '/reports': 'Reports & Exports',
  '/quality': 'Code Quality Dashboard',
  '/quality/issues': 'Code Issues',
  '/quality/debt': 'Technical Debt Tracker',
  '/quality/settings': 'Quality Settings',
  '/security': 'Security Monitoring & Audit',
  '/profile': 'User Profile',
  '/settings': 'Workspace Settings',
};

function SidebarContent({ user, onClose, onLogout }) {
  return (
    <div className="flex flex-col h-full bg-white border-r border-slate-200/90">
      <div className="h-14 px-4 border-b border-slate-100 flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="h-8 w-8 rounded-lg bg-indigo-600 text-white flex items-center justify-center shadow-sm">
            <Activity className="h-4 w-4" />
          </div>
          <div>
            <span className="text-sm font-bold tracking-tight text-slate-900">DevPulse</span>
            <span className="block text-[10px] font-medium text-slate-400 uppercase tracking-wider">SaaS Platform</span>
          </div>
        </div>
        <button
          type="button"
          onClick={onClose}
          className="lg:hidden p-1 rounded-md text-slate-500 hover:bg-slate-100"
        >
          <X className="h-4 w-4" />
        </button>
      </div>

      <nav className="flex-1 overflow-y-auto px-3 py-4 space-y-5">
        {NAV_GROUPS.map((group) => {
          const userRoles = user?.roles || [];
          const visibleItems = group.items.filter(
            (item) => !item.roles || item.roles.some((r) => userRoles.includes(r))
          );
          if (visibleItems.length === 0) return null;
          return (
            <div key={group.label}>
              <p className="px-2.5 mb-1.5 text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                {group.label}
              </p>
              <div className="space-y-0.5">
                {visibleItems.map((item) => {
                  const Icon = item.icon;
                  return (
                    <NavLink
                      key={item.to}
                      to={item.to}
                      onClick={onClose}
                      className={({ isActive }) =>
                        `flex items-center gap-2.5 px-2.5 py-2 rounded-lg text-sm font-medium transition-colors ${
                          isActive
                            ? 'bg-indigo-50 text-indigo-700'
                            : 'text-slate-600 hover:text-slate-900 hover:bg-slate-100/80'
                        }`
                      }
                    >
                      <Icon className="h-4 w-4 shrink-0" />
                      <span>{item.label}</span>
                    </NavLink>
                  );
                })}
              </div>
            </div>
          );
        })}
      </nav>

      <div className="p-3 border-t border-slate-100">
        <div className="rounded-xl bg-slate-50 border border-slate-200/70 p-3">
          <div className="flex items-center gap-2.5">
            <div className="h-8 w-8 rounded-full bg-indigo-100 text-indigo-700 font-semibold text-xs flex items-center justify-center shrink-0">
              {(user?.fullName || user?.username || 'U').slice(0, 2).toUpperCase()}
            </div>
            <div className="min-w-0 flex-1">
              <p className="text-xs font-semibold text-slate-900 truncate">{user?.fullName}</p>
              <p className="text-[11px] text-slate-500 truncate">@{user?.username}</p>
            </div>
          </div>
          <div className="mt-2.5 flex items-center justify-between gap-2">
            <div className="flex flex-wrap gap-1">
              {(user?.roles || []).map((r) => (
                <Badge key={r} value={r} />
              ))}
            </div>
            <button
              type="button"
              onClick={onLogout}
              title="Sign out"
              className="p-1.5 rounded-lg text-slate-500 hover:text-rose-600 hover:bg-rose-50 transition-colors"
            >
              <LogOut className="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}

export default function AppLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [sidebarOpen, setSidebarOpen] = useState(false);
  const [githubStatus, setGithubStatus] = useState(null);

  const loadGitHubStatus = useCallback(() => {
    if (!user?.id) {
      setGithubStatus(null);
      return () => {};
    }
    let active = true;
    githubApi
      .getStatus()
      .then((res) => {
        if (active) setGithubStatus(res ?? null);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [user?.id]);

  useEffect(() => {
    const cancel = loadGitHubStatus();
    const handleStatusChanged = () => loadGitHubStatus();
    window.addEventListener('devpulse:github-status-changed', handleStatusChanged);
    return () => {
      cancel();
      window.removeEventListener('devpulse:github-status-changed', handleStatusChanged);
    };
  }, [loadGitHubStatus]);

  const currentTitle =
    Object.entries(ROUTE_TITLES).find(([prefix]) => location.pathname.startsWith(prefix))?.[1] || 'DevPulse';

  const handleLogout = () => {
    logout();
    navigate('/login');
  };

  return (
    <div className="min-h-screen flex bg-slate-50">
      {/* Desktop Sidebar */}
      <aside className="hidden lg:block w-60 shrink-0 sticky top-0 h-screen">
        <SidebarContent user={user} onClose={() => setSidebarOpen(false)} onLogout={handleLogout} />
      </aside>

      {/* Mobile Drawer */}
      {sidebarOpen && (
        <div className="fixed inset-0 z-50 lg:hidden flex">
          <div className="fixed inset-0 bg-slate-900/40" onClick={() => setSidebarOpen(false)} />
          <div className="relative w-64 max-w-[80vw] h-full z-10">
            <SidebarContent user={user} onClose={() => setSidebarOpen(false)} onLogout={handleLogout} />
          </div>
        </div>
      )}

      {/* Main Content */}
      <div className="flex-1 min-w-0 flex flex-col overflow-x-hidden">
        <header className="sticky top-0 z-30 h-14 bg-white/90 backdrop-blur border-b border-slate-200/90 px-4 sm:px-6 flex items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setSidebarOpen(true)}
              className="lg:hidden p-1.5 rounded-lg text-slate-600 hover:bg-slate-100"
            >
              <Menu className="h-5 w-5" />
            </button>
            <h1 className="text-sm sm:text-base font-semibold text-slate-900 truncate">{currentTitle}</h1>
          </div>

          <div className="flex items-center gap-3">
            <NotificationBell />

            <NavLink
              to="/settings"
              className={`hidden sm:inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-xs font-medium border transition-colors ${
                githubStatus?.connected
                  ? 'bg-emerald-50 text-emerald-700 border-emerald-200 hover:bg-emerald-100'
                  : 'bg-slate-50 text-slate-600 border-slate-200 hover:bg-slate-100'
              }`}
            >
              <Github className="h-3.5 w-3.5" />
              {githubStatus?.connected ? `GitHub: @${githubStatus.githubLogin}` : 'GitHub Not Linked'}
            </NavLink>

            <NavLink
              to="/profile"
              className="inline-flex items-center gap-2 px-2.5 py-1.5 rounded-lg hover:bg-slate-100 text-xs font-medium text-slate-700 transition-colors"
            >
              <span className="h-6 w-6 rounded-full bg-slate-900 text-white flex items-center justify-center text-[11px] font-semibold">
                {(user?.fullName || user?.username || 'U').slice(0, 1).toUpperCase()}
              </span>
              <span className="hidden md:inline">{user?.fullName}</span>
            </NavLink>
          </div>
        </header>

        <main className="flex-1 p-4 sm:p-6 max-w-7xl w-full mx-auto">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
