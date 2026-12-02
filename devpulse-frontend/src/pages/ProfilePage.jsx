import { useEffect, useState } from 'react';
import { Save } from 'lucide-react';
import { userApi } from '../api/services';
import { getErrorMessage } from '../api/axiosClient';
import { useAuth } from '../context/AuthContext';
import { useToast } from '../context/ToastContext';
import { Card, CardHeader } from '../components/common/Card';
import Badge from '../components/common/Badge';
import { formatDateTime } from '../utils/formatters';

export default function ProfilePage() {
  const { user, refreshProfile } = useAuth();
  const toast = useToast();

  const [form, setForm] = useState({
    fullName: '',
    jobTitle: '',
    githubUsername: '',
    avatarUrl: '',
    bio: '',
  });
  const [saving, setSaving] = useState(false);
  const [avatarError, setAvatarError] = useState(false);

  useEffect(() => {
    if (user) {
      setForm({
        fullName: user.fullName || '',
        jobTitle: user.jobTitle || '',
        githubUsername: user.githubUsername || '',
        avatarUrl: user.avatarUrl || '',
        bio: user.bio || '',
      });
      setAvatarError(false);
    }
  }, [user]);

  const handleSubmit = async (e) => {
    e.preventDefault();
    setSaving(true);
    try {
      await userApi.updateMe(form);
      await refreshProfile();
      toast.success('Profile updated');
    } catch (err) {
      toast.error(getErrorMessage(err, 'Failed to update profile'));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="max-w-3xl space-y-6">
      <div>
        <h2 className="text-lg font-semibold text-slate-900">User Profile</h2>
        <p className="text-xs text-slate-500">Manage your public identity and GitHub contributor mapping.</p>
      </div>

      <Card className="p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div className="flex items-center gap-4">
          {form.avatarUrl && !avatarError ? (
            <img
              src={form.avatarUrl}
              alt={user?.fullName || user?.username || 'Avatar'}
              onError={() => setAvatarError(true)}
              className="h-14 w-14 rounded-2xl object-cover border border-slate-200 shrink-0"
            />
          ) : (
            <div className="h-14 w-14 rounded-2xl bg-indigo-600 text-white font-bold text-lg flex items-center justify-center shrink-0">
              {(user?.fullName || user?.username || 'U').slice(0, 2).toUpperCase()}
            </div>
          )}
          <div>
            <h3 className="text-base font-semibold text-slate-900">{user?.fullName}</h3>
            <p className="text-xs text-slate-500">
              @{user?.username} · {user?.email}
            </p>
            <p className="text-[11px] text-slate-400 mt-1">Member since {formatDateTime(user?.createdAt)}</p>
          </div>
        </div>
        <div className="flex flex-wrap gap-1.5">
          {(user?.roles || []).map((r) => (
            <Badge key={r} value={r} />
          ))}
        </div>
      </Card>

      <Card>
        <CardHeader title="Edit Profile Details" />
        <form onSubmit={handleSubmit} className="p-5 space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Full Name *</label>
              <input
                type="text"
                value={form.fullName}
                onChange={(e) => setForm({ ...form, fullName: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
                required
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Job Title</label>
              <input
                type="text"
                value={form.jobTitle}
                onChange={(e) => setForm({ ...form, jobTitle: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">GitHub Username</label>
              <input
                type="text"
                value={form.githubUsername}
                onChange={(e) => setForm({ ...form, githubUsername: e.target.value })}
                placeholder="Matches GitHub commits & PR authors"
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
            <div>
              <label className="block text-xs font-semibold text-slate-700 mb-1">Avatar URL</label>
              <input
                type="url"
                value={form.avatarUrl}
                onChange={(e) => setForm({ ...form, avatarUrl: e.target.value })}
                className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
              />
            </div>
          </div>

          <div>
            <label className="block text-xs font-semibold text-slate-700 mb-1">Bio</label>
            <textarea
              rows={3}
              value={form.bio}
              onChange={(e) => setForm({ ...form, bio: e.target.value })}
              className="w-full px-3 py-2 text-sm border border-slate-200 rounded-lg"
            />
          </div>

          <div className="flex justify-end">
            <button
              type="submit"
              disabled={saving}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-lg bg-indigo-600 hover:bg-indigo-700 text-white text-xs font-semibold disabled:opacity-60"
            >
              <Save className="h-3.5 w-3.5" />
              {saving ? 'Saving...' : 'Save Profile'}
            </button>
          </div>
        </form>
      </Card>
    </div>
  );
}
