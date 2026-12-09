import axiosClient from './axiosClient';

export const authApi = {
  login: (payload) => axiosClient.post('/auth/login', payload).then((r) => r.data),
  register: (payload) => axiosClient.post('/auth/register', payload).then((r) => r.data),
  logout: () => axiosClient.post('/auth/logout').then((r) => r.data),
};

export const userApi = {
  getMe: () => axiosClient.get('/users/me').then((r) => r.data),
  updateMe: (payload) => axiosClient.put('/users/me', payload).then((r) => r.data),
  changePassword: (payload) => axiosClient.post('/users/me/change-password', payload).then((r) => r.data),
  list: (params) => axiosClient.get('/users', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/users/${id}`).then((r) => r.data),
  updateRoles: (id, roles) => axiosClient.patch(`/users/${id}/roles`, { roles }).then((r) => r.data),
};

export const dashboardApi = {
  getSummary: (projectId) =>
    axiosClient.get('/dashboard/summary', { params: projectId ? { projectId } : {} }).then((r) => r.data),
};

export const analyticsApi = {
  getDeveloperAnalytics: (params) =>
    axiosClient.get('/analytics/developers', { params }).then((r) => r.data),
};

export const projectApi = {
  list: (params) => axiosClient.get('/projects', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/projects/${id}`).then((r) => r.data),
  create: (payload) => axiosClient.post('/projects', payload).then((r) => r.data),
  update: (id, payload) => axiosClient.put(`/projects/${id}`, payload).then((r) => r.data),
  remove: (id) => axiosClient.delete(`/projects/${id}`).then((r) => r.data),
  getMembers: (id, params) => axiosClient.get(`/projects/${id}/members`, { params }).then((r) => r.data),
  addMember: (id, payload) => axiosClient.post(`/projects/${id}/members`, payload).then((r) => r.data),
  updateMemberRole: (id, userId, projectRole) =>
    axiosClient.patch(`/projects/${id}/members/${userId}/role`, { projectRole }).then((r) => r.data),
  removeMember: (id, userId) => axiosClient.delete(`/projects/${id}/members/${userId}`).then((r) => r.data),
  getHealth: (id) => axiosClient.get(`/projects/${id}/health`).then((r) => r.data),
  captureHealthSnapshot: (id) => axiosClient.post(`/projects/${id}/health/snapshot`).then((r) => r.data),
  getHealthHistory: (id) => axiosClient.get(`/projects/${id}/health/history`).then((r) => r.data),
};

export const repositoryApi = {
  list: (params) => axiosClient.get('/repositories', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/repositories/${id}`).then((r) => r.data),
  getDetails: (id) => axiosClient.get(`/repositories/${id}/details`).then((r) => r.data),
  create: (payload) => axiosClient.post('/repositories', payload).then((r) => r.data),
  update: (id, payload) => axiosClient.put(`/repositories/${id}`, payload).then((r) => r.data),
  remove: (id) => axiosClient.delete(`/repositories/${id}`).then((r) => r.data),
  sync: (id) => axiosClient.post(`/repositories/${id}/sync`).then((r) => r.data),
  getCommits: (id, params) => axiosClient.get(`/repositories/${id}/commits`, { params }).then((r) => r.data),
  getPullRequests: (id, params) => axiosClient.get(`/repositories/${id}/pull-requests`, { params }).then((r) => r.data),
  getIssues: (id, params) => axiosClient.get(`/repositories/${id}/issues`, { params }).then((r) => r.data),
  getContributors: (id) => axiosClient.get(`/repositories/${id}/contributors`).then((r) => r.data),
};

export const githubApi = {
  getAuthorizeUrl: () => axiosClient.get('/github/oauth/authorize').then((r) => r.data),
  completeCallback: (payload) => axiosClient.post('/github/oauth/callback', payload).then((r) => r.data),
  getStatus: () => axiosClient.get('/github/oauth/status').then((r) => r.data),
  disconnect: () => axiosClient.delete('/github/oauth/disconnect').then((r) => r.data),
  listRemoteRepos: (params) => axiosClient.get('/github/repositories/remote', { params }).then((r) => r.data),
  importRepo: (payload) => axiosClient.post('/github/repositories/import', payload).then((r) => r.data),
};

export const issueApi = {
  list: (params) => axiosClient.get('/issues', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/issues/${id}`).then((r) => r.data),
  create: (payload) => axiosClient.post('/issues', payload).then((r) => r.data),
  update: (id, payload) => axiosClient.put(`/issues/${id}`, payload).then((r) => r.data),
  assign: (id, assigneeId) => axiosClient.patch(`/issues/${id}/assign`, { assigneeId }).then((r) => r.data),
  updateStatus: (id, status, resolutionNotes) =>
    axiosClient.patch(`/issues/${id}/status`, { status, resolutionNotes }).then((r) => r.data),
  updatePriority: (id, priority) => axiosClient.patch(`/issues/${id}/priority`, { priority }).then((r) => r.data),
  getHistory: (id) => axiosClient.get(`/issues/${id}/history`).then((r) => r.data),
  remove: (id) => axiosClient.delete(`/issues/${id}`).then((r) => r.data),
};

export const taskApi = {
  list: (params) => axiosClient.get('/tasks', { params }).then((r) => r.data),
  listOverdue: (params) => axiosClient.get('/tasks/overdue', { params }).then((r) => r.data),
  create: (payload) => axiosClient.post('/tasks', payload).then((r) => r.data),
  update: (id, payload) => axiosClient.put(`/tasks/${id}`, payload).then((r) => r.data),
  assign: (id, assigneeId) => axiosClient.patch(`/tasks/${id}/assign`, { assigneeId }).then((r) => r.data),
  updateStatus: (id, status, loggedHours) =>
    axiosClient.patch(`/tasks/${id}/status`, { status, loggedHours }).then((r) => r.data),
  updateDeadline: (id, dueDate) => axiosClient.patch(`/tasks/${id}/deadline`, { dueDate }).then((r) => r.data),
  remove: (id) => axiosClient.delete(`/tasks/${id}`).then((r) => r.data),
};

export const reportApi = {
  list: (params) => axiosClient.get('/reports', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/reports/${id}`).then((r) => r.data),
  generate: (payload) => axiosClient.post('/reports/generate', payload).then((r) => r.data),
  preview: (params) => axiosClient.get('/reports/preview', { params }).then((r) => r.data),
  exportCustom: (params) => axiosClient.get('/reports/export-custom', { params, responseType: 'blob' }).then((r) => r.data),
  exportReport: (id, format = 'csv') =>
    axiosClient.get(`/reports/${id}/export`, { params: { format }, responseType: 'blob' }).then((r) => r.data),
};

export const activityApi = {
  list: (params) => axiosClient.get('/activity-logs', { params }).then((r) => r.data),
};

export const teamApi = {
  listMembers: (params) => axiosClient.get('/team/members', { params }).then((r) => r.data),
};

export const adminApi = {
  listUsers: (params) => axiosClient.get('/admin/users', { params }).then((r) => r.data),
  updateUserRole: (id, payload) => axiosClient.put(`/admin/users/${id}/role`, payload).then((r) => r.data),
  updateUserStatus: (id, active) => axiosClient.patch(`/admin/users/${id}/status`, { active }).then((r) => r.data),
};

export const qualityApi = {
  getDashboard: (params) => axiosClient.get('/quality/dashboard', { params }).then((r) => r.data),
  getIntegration: (projectId) => axiosClient.get(`/quality/projects/${projectId}/integration`).then((r) => r.data),
  configureIntegration: (projectId, payload) =>
    axiosClient.put(`/quality/projects/${projectId}/integration`, payload).then((r) => r.data),
  syncSonarQube: (projectId) => axiosClient.post(`/quality/projects/${projectId}/sync/sonarqube`).then((r) => r.data),
  importStaticAnalysis: (payload) => axiosClient.post('/quality/analyses/import', payload).then((r) => r.data),
  getIssues: (params) => axiosClient.get('/quality/issues', { params }).then((r) => r.data),
  getIssueDetails: (id) => axiosClient.get(`/quality/issues/${id}`).then((r) => r.data),
  assignIssue: (id, assigneeId) => axiosClient.patch(`/quality/issues/${id}/assign`, { assigneeId }).then((r) => r.data),
  updateIssueStatus: (id, payload) => axiosClient.patch(`/quality/issues/${id}/status`, payload).then((r) => r.data),
  getDebtSummary: (params) => axiosClient.get('/quality/debt/summary', { params }).then((r) => r.data),
  getDebtRecords: (params) => axiosClient.get('/quality/debt/records', { params }).then((r) => r.data),
  createDebtRecord: (payload) => axiosClient.post('/quality/debt/records', payload).then((r) => r.data),
  assignDebtRecord: (id, assigneeId) =>
    axiosClient.patch(`/quality/debt/records/${id}/assign`, { assigneeId }).then((r) => r.data),
  updateDebtRecord: (id, payload) => axiosClient.patch(`/quality/debt/records/${id}/status`, payload).then((r) => r.data),
  getQualityGate: (projectId) => axiosClient.get(`/quality/projects/${projectId}/quality-gate`).then((r) => r.data),
  updateQualityGate: (projectId, payload) =>
    axiosClient.put(`/quality/projects/${projectId}/quality-gate`, payload).then((r) => r.data),
};

export const notificationApi = {
  list: (params) => axiosClient.get('/notifications', { params }).then((r) => r.data),
  getUnreadCount: () => axiosClient.get('/notifications/unread-count').then((r) => r.data),
  markAsRead: (id) => axiosClient.patch(`/notifications/${id}/read`).then((r) => r.data),
  markAllAsRead: () => axiosClient.patch('/notifications/read-all').then((r) => r.data),
  dismiss: (id) => axiosClient.delete(`/notifications/${id}`).then((r) => r.data),
};

export const workloadApi = {
  getSummary: (params) => axiosClient.get('/workload/summary', { params }).then((r) => r.data),
};

export const sprintApi = {
  list: (params) => axiosClient.get('/sprints', { params }).then((r) => r.data),
  getById: (id) => axiosClient.get(`/sprints/${id}`).then((r) => r.data),
  getBoard: (id) => axiosClient.get(`/sprints/${id}/board`).then((r) => r.data),
  getBurndown: (id) => axiosClient.get(`/sprints/${id}/burndown`).then((r) => r.data),
  getProjectBacklog: (projectId) => axiosClient.get(`/sprints/projects/${projectId}/backlog`).then((r) => r.data),
  create: (payload) => axiosClient.post('/sprints', payload).then((r) => r.data),
  update: (id, payload) => axiosClient.put(`/sprints/${id}`, payload).then((r) => r.data),
  updateStatus: (id, status) => axiosClient.patch(`/sprints/${id}/status`, { status }).then((r) => r.data),
  assignItems: (id, payload) => axiosClient.post(`/sprints/${id}/tasks`, payload).then((r) => r.data),
  moveTask: (taskId, targetSprintId) =>
    axiosClient.patch(`/sprints/tasks/${taskId}/move`, { targetSprintId }).then((r) => r.data),
  remove: (id) => axiosClient.delete(`/sprints/${id}`).then((r) => r.data),
};

export const aiReviewApi = {
  getConfig: () => axiosClient.get('/ai-reviews/config').then((r) => r.data),
  listPullRequests: (params) => axiosClient.get('/ai-reviews/pull-requests', { params }).then((r) => r.data),
  triggerReview: (pullRequestId, payload = {}) =>
    axiosClient.post(`/ai-reviews/pull-requests/${pullRequestId}`, payload).then((r) => r.data),
  listHistory: (params) => axiosClient.get('/ai-reviews', { params }).then((r) => r.data),
  getById: (id, params) => axiosClient.get(`/ai-reviews/${id}`, { params }).then((r) => r.data),
  updateFindingStatus: (findingId, status) =>
    axiosClient.patch(`/ai-reviews/findings/${findingId}/status`, { status }).then((r) => r.data),
};

export const securityApi = {
  getOverview: (params) => axiosClient.get('/security/overview', { params }).then((r) => r.data),
  getEvents: (params) => axiosClient.get('/security/events', { params }).then((r) => r.data),
  getEventById: (id) => axiosClient.get(`/security/events/${id}`).then((r) => r.data),
  getAlerts: (params) => axiosClient.get('/security/alerts', { params }).then((r) => r.data),
  updateAlertStatus: (id, status) => axiosClient.patch(`/security/alerts/${id}/status`, { status }).then((r) => r.data),
};
