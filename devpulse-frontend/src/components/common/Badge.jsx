const VARIANT_STYLES = {
  neutral: 'bg-slate-100 text-slate-700 border-slate-200',
  indigo: 'bg-indigo-50 text-indigo-700 border-indigo-200',
  emerald: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  amber: 'bg-amber-50 text-amber-700 border-amber-200',
  rose: 'bg-rose-50 text-rose-700 border-rose-200',
  sky: 'bg-sky-50 text-sky-700 border-sky-200',
  violet: 'bg-violet-50 text-violet-700 border-violet-200',
};

const VALUE_TO_VARIANT = {
  ACTIVE: 'emerald',
  INACTIVE: 'rose',
  SYNCED: 'emerald',
  MERGED: 'violet',
  RESOLVED: 'emerald',
  DONE: 'emerald',
  COMPLETED: 'emerald',
  OPEN: 'sky',
  TODO: 'neutral',
  PLANNING: 'indigo',
  PENDING: 'amber',
  SYNCING: 'indigo',
  IN_PROGRESS: 'indigo',
  IN_REVIEW: 'violet',
  REOPENED: 'amber',
  ON_HOLD: 'amber',
  BLOCKED: 'rose',
  FAILED: 'rose',
  CLOSED: 'neutral',
  ARCHIVED: 'neutral',
  LOW: 'neutral',
  MEDIUM: 'sky',
  HIGH: 'amber',
  CRITICAL: 'rose',
  MINOR: 'neutral',
  MODERATE: 'sky',
  MAJOR: 'amber',
  BLOCKER: 'rose',
  ADMIN: 'rose',
  PROJECT_MANAGER: 'indigo',
  DEVELOPER: 'emerald',
  OWNER: 'indigo',
  TECH_LEAD: 'violet',
  QA_ENGINEER: 'sky',
  VIEWER: 'neutral',
  ROLES_UPDATED: 'indigo',
  USER_ACTIVATED: 'emerald',
  USER_DEACTIVATED: 'rose',
  MEMBER_ADDED: 'emerald',
  MEMBER_REMOVED: 'amber',
  UNAUTHORIZED_ACCESS: 'rose',
  PASSED: 'emerald',
  NOT_EVALUATED: 'neutral',
  UNCONFIGURED: 'neutral',
  NEVER_RUN: 'amber',
  INFORMATIONAL: 'neutral',
  FALSE_POSITIVE: 'neutral',
  ACCEPTED_RISK: 'amber',
  DEFERRED: 'amber',
  WONT_FIX: 'neutral',
  BUG: 'rose',
  VULNERABILITY: 'rose',
  SECURITY_HOTSPOT: 'amber',
  DEPENDENCY: 'amber',
  CODE_SMELL: 'sky',
  STYLE: 'neutral',
  DUPLICATION: 'violet',
  A: 'emerald',
  B: 'sky',
  C: 'amber',
  D: 'rose',
  E: 'rose',
};

export default function Badge({ children, value, variant, className = '' }) {
  const resolvedVariant = variant || VALUE_TO_VARIANT[value] || 'neutral';
  const style = VARIANT_STYLES[resolvedVariant] || VARIANT_STYLES.neutral;
  const label = children ?? (typeof value === 'string' ? value.replace(/_/g, ' ') : value);

  return (
    <span
      className={`inline-flex items-center px-2 py-0.5 rounded-md text-xs font-medium border whitespace-nowrap ${style} ${className}`}
    >
      {label}
    </span>
  );
}
