import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { CheckCircle2, Github, KeyRound, ShieldAlert, Unlink } from 'lucide-react';
import { githubApi, userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader } from '../components/common/Card';
import { SectionLoader } from '../components/common/Spinner';
import { formatDateTime } from '../utils/formatters';

function formatOAuthCallbackError(errorCode, errorDescription) {
  if (errorCode === 'access_denied') {
    return 'GitHub authorization was denied. Your GitHub account was not connected.';
  }
  if (errorCode === 'redirect_uri_mismatch') {
    return 'GitHub OAuth redirect URI mismatch. Verify the GitHub OAuth App callback URL.';
  }
  const safeDesc = (errorDescription || '')
    .replace(/(token|secret|code)=[^&\s]+/gi, '')
    .replace(/[\r\n\t]+/g, ' ')
    .trim();
  if (safeDesc && safeDesc.length <= 160 && !/^https?:\/\//i.test(safeDesc)) {
    return safeDesc;
  }
  return `GitHub authorization could not be completed (${errorCode || 'oauth_error'}).`;
}

export default function SettingsPage() {
  const { refreshProfile } = useAuth();
  const toast = useToast();
  const [searchParams, setSearchParams] = useSearchParams();

  const [ghStatus, setGhStatus] = useState(null);
  const [loadingGh, setLoadingGh] = useState(true);
  const [connecting, setConnecting] = useState(false);

  const [pwdForm, setPwdForm] = useState({ currentPassword: '', newPassword: '', confirmPassword: '' });
  const [savingPwd, setSavingPwd] = useState(false);
  const handledOAuthStateRef = useRef(null);

  const loadGitHubStatus = useCallback(async () => {
    setLoadingGh(true);
    try {
      setGhStatus(await githubApi.getStatus());
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to check GitHub OAuth status'));
    } finally {
      setLoadingGh(false);
    }
  }, [toast]);

  // Handle GitHub OAuth callback redirect (?code=...&state=... or ?error=...)
  useEffect(() => {
    const error = searchParams.get('error');
    const errorDescription = searchParams.get('error_description');
    const code = searchParams.get('code');
    const state = searchParams.get('state');
    const callbackFlag = searchParams.get('github_oauth');

    if (error) {
      const guardKey = `error:${error}:${state || 'none'}`;
      if (handledOAuthStateRef.current !== guardKey) {
        handledOAuthStateRef.current = guardKey;
        toast.error(formatOAuthCallbackError(error, errorDescription), 'GitHub Authorization Failed');
      }
      setSearchParams({}, { replace: true });
      return;
    }

    if (code && state) {
      const guardKey = `code:${state}`;
      if (handledOAuthStateRef.current === guardKey) {
        return;
      }
      handledOAuthStateRef.current = guardKey;
      setLoadingGh(false);
      setConnecting(true);
      githubApi
        .completeCallback({ code, state })
        .then(async (res) => {
          setGhStatus(res);
          window.dispatchEvent(new Event('devpulse:github-status-changed'));
          await refreshProfile();
          toast.success(`Connected GitHub account @${res.githubLogin}`);
        })
        .catch((err) => {
          toast.error(getErrorMessage(err, 'GitHub OAuth connection failed'));
          loadGitHubStatus();
        })
        .finally(() => {
          setSearchParams({}, { replace: true });
          setConnecting(false);
        });
    } else if (callbackFlag === 'callback') {
      const guardKey = 'incomplete:callback';
      if (handledOAuthStateRef.current !== guardKey) {
        handledOAuthStateRef.current = guardKey;
        toast.error('GitHub OAuth callback was missing required authorization parameters.', 'GitHub Authorization Failed');
      }
      setSearchParams({}, { replace: true });
    } else {
      loadGitHubStatus();
    }
  }, [searchParams, setSearchParams, refreshProfile, toast, loadGitHubStatus]);

  const handleConnectGitHub = async () => {
    setConnecting(true);
    try {
      const res = await githubApi.getAuthorizeUrl();
      if (!res.oauthConfigured || !res.authorizeUrl) {
        toast.info(
          'Set GITHUB_CLIENT_ID and GITHUB_CLIENT_SECRET on the backend to enable interactive GitHub OAuth.',
          'OAuth Not Configured'
        );
        setConnecting(false);
        return;
      }
      window.location.href = res.authorizeUrl;
    } catch (err) {
      toast.error(getErrorMessage(err, 'Unable to initiate GitHub OAuth'));
      setConnecting(false);
    }
  };

  const handleDisconnectGitHub = async () => {
    if (!window.confirm('Disconnect your GitHub OAuth token from DevPulse?')) return;
    try {
      await githubApi.disconnect();
      toast.success('GitHub account disconnected');
      window.dispatchEvent(new Event('devpulse:github-status-changed'));
      await refreshProfile();
      loadGitHubStatus();
    } catch (err) {
      toast.error(getErrorMessage(err));
    }
  };

  const handlePasswordChange = async (e) => {
    e.preventDefault();
    if (pwdForm.newPassword !== pwdForm.confirmPassword) {
      toast.error('New password and confirmation do not match');
      return;
    }
    setSavingPwd(true);
    try {
      await userApi.changePassword({
        currentPassword: pwdForm.currentPassword,
        newPassword: pwdForm.newPassword,
      });
      toast.success('Password updated successfully');
      setPwdForm({ currentPassword: '', newPassword: '', confirmPassword: '' });
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to change password'));
    } finally {
      setSavingPwd(false);
    }
  };

  return (
    <div className="max-w-3xl space-y-6">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">Workspace & Security Settings</h2>
        <p className="text-xs text-slate-500">Manage GitHub OAuth integration, API rate limits, and account credentials.</p>
      </div>

      {/* GitHub OAuth Card */}
      <Card>
        <CardHeader
          title="GitHub OAuth Integration"
          subtitle="Tokens are encrypted with AES-256-GCM on the Spring Boot backend and never exposed to the browser."
        />
        <div className="p-5">
          {loadingGh || connecting ? (
            <SectionLoader label={connecting ? 'Completing GitHub OAuth handshake...' : 'Checking GitHub status...'} />
          ) : ghStatus?.connected ? (
            <div className="space-y-4">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-4 rounded-xl bg-emerald-50/70 border border-emerald-200">
                <div className="flex items-center gap-3">
                  <CheckCircle2 className="h-5 w-5 text-emerald-600 shrink-0" />
                  <div>
                    <p className="text-sm font-semibold text-slate-900">
                      Connected as <span className="font-mono">@{ghStatus.githubLogin}</span>
                    </p>
                    <p className="text-xs text-slate-600">
                      Scopes: {ghStatus.tokenScope || 'repo, read:user'} · Connected {formatDateTime(ghStatus.connectedAt)}
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={handleDisconnectGitHub}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-rose-200 bg-white text-rose-700 hover:bg-rose-50 text-xs font-semibold"
                >
                  <Unlink className="h-3.5 w-3.5" />
                  Disconnect
                </button>
              </div>

              {ghStatus.rateLimit && (
                <div className="text-xs text-slate-600 bg-slate-50 border border-slate-200/80 rounded-lg px-3.5 py-2.5">
                  GitHub API Rate Limit: <strong>{ghStatus.rateLimit.remaining}</strong> / {ghStatus.rateLimit.limit} remaining
                  {ghStatus.rateLimit.resetAt ? ` (resets ${formatDateTime(ghStatus.rateLimit.resetAt)})` : ''}
                </div>
              )}
            </div>
          ) : (
            <div className="space-y-4">
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4 p-4 rounded-xl bg-slate-50 border border-slate-200">
                <div className="flex items-start gap-3">
                  <Github className="h-5 w-5 text-slate-700 mt-0.5 shrink-0" />
                  <div>
                    <p className="text-sm font-semibold text-slate-900">Connect your GitHub Account</p>
                    <p className="text-xs text-slate-600 mt-0.5">
                      Import private/organization repositories and raise GitHub API rate limits to 5,000 req/hour.
                    </p>
                  </div>
                </div>
                <button
                  type="button"
                  onClick={handleConnectGitHub}
                  className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-slate-900 hover:bg-slate-800 text-white text-xs font-semibold shrink-0"
                >
                  <Github className="h-4 w-4" />
                  Authorize GitHub
                </button>
              </div>

              {ghStatus && !ghStatus.oauthConfigured && (
                <div className="flex items-start gap-2.5 p-3.5 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-800">
                  <ShieldAlert className="h-4 w-4 shrink-0 mt-0.5" />
                  <div>
                    <strong>Backend OAuth Client Not Set:</strong> Configure <code>GITHUB_CLIENT_ID</code> and{' '}
                    <code>GITHUB_CLIENT_SECRET</code> in the Spring Boot environment to activate OAuth login. Public GitHub repositories can still be synced without OAuth.
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </Card>

      {/* Change Password Card */}
      <Card>
        <CardHeader title="Change Password" subtitle="Update your BCrypt-protected DevPulse password" />
        <form onSubmit={handlePasswordChange} className="p-5 space-y-4">
          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Current Password *</label>
            <input
              type="password"
              value={pwdForm.currentPassword}
              onChange={(e) => setPwdForm({ ...pwdForm, currentPassword: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              required
            />
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">New Password (min 8 chars) *</label>
              <input
                type="password"
                value={pwdForm.newPassword}
                onChange={(e) => setPwdForm({ ...pwdForm, newPassword: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Confirm New Password *</label>
              <input
                type="password"
                value={pwdForm.confirmPassword}
                onChange={(e) => setPwdForm({ ...pwdForm, confirmPassword: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
          </div>
          <div className="flex justify-end">
            <button
              type="submit"
              disabled={savingPwd}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold disabled:opacity-60"
            >
              <KeyRound className="h-3.5 w-3.5" />
              {savingPwd ? 'Updating...' : 'Update Password'}
            </button>
          </div>
        </form>
      </Card>
    </div>
  );
}
