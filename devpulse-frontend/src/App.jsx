import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { AuthProvider } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import ProtectedRoute from './components/common/ProtectedRoute';
import AppLayout from './components/layout/AppLayout';
import LoginPage from './pages/LoginPage';
import RegisterPage from './pages/RegisterPage';
import DashboardPage from './pages/DashboardPage';
import ProjectsPage from './pages/ProjectsPage';
import ProjectDetailsPage from './pages/ProjectDetailsPage';
import RepositoriesPage from './pages/RepositoriesPage';
import RepositoryDetailsPage from './pages/RepositoryDetailsPage';
import IssuesPage from './pages/IssuesPage';
import TasksPage from './pages/TasksPage';
import DevelopersPage from './pages/DevelopersPage';
import TeamManagementPage from './pages/TeamManagementPage';
import AdminUsersPage from './pages/AdminUsersPage';
import AnalyticsPage from './pages/AnalyticsPage';
import ReportsPage from './pages/ReportsPage';
import CodeQualityDashboardPage from './pages/CodeQualityDashboardPage';
import CodeIssuesPage from './pages/CodeIssuesPage';
import TechnicalDebtPage from './pages/TechnicalDebtPage';
import QualitySettingsPage from './pages/QualitySettingsPage';
import NotificationsPage from './pages/NotificationsPage';
import TeamWorkloadPage from './pages/TeamWorkloadPage';
import SprintsPage from './pages/SprintsPage';
import AiCodeReviewPage from './pages/AiCodeReviewPage';
import SecurityMonitoringPage from './pages/SecurityMonitoringPage';
import ProfilePage from './pages/ProfilePage';
import SettingsPage from './pages/SettingsPage';

export default function App() {
  return (
    <ToastProvider>
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/register" element={<RegisterPage />} />

            <Route
              element={
                <ProtectedRoute>
                  <AppLayout />
                </ProtectedRoute>
              }
            >
              <Route path="/" element={<Navigate to="/dashboard" replace />} />
              <Route path="/dashboard" element={<DashboardPage />} />
              <Route path="/projects" element={<ProjectsPage />} />
              <Route path="/projects/:id" element={<ProjectDetailsPage />} />
              <Route path="/repositories" element={<RepositoriesPage />} />
              <Route path="/repositories/:id" element={<RepositoryDetailsPage />} />
              <Route path="/issues" element={<IssuesPage />} />
              <Route path="/tasks" element={<TasksPage />} />
              <Route path="/sprints" element={<SprintsPage />} />
              <Route path="/workload" element={<TeamWorkloadPage />} />
              <Route path="/notifications" element={<NotificationsPage />} />
              <Route path="/developers" element={<DevelopersPage />} />
              <Route path="/team" element={<TeamManagementPage />} />
              <Route
                path="/admin/users"
                element={
                  <ProtectedRoute allowedRoles={['ADMIN']}>
                    <AdminUsersPage />
                  </ProtectedRoute>
                }
              />
              <Route path="/analytics" element={<AnalyticsPage />} />
              <Route path="/reports" element={<ReportsPage />} />
              <Route path="/ai-reviews" element={<AiCodeReviewPage />} />
              <Route path="/quality" element={<CodeQualityDashboardPage />} />
              <Route path="/quality/issues" element={<CodeIssuesPage />} />
              <Route path="/quality/debt" element={<TechnicalDebtPage />} />
              <Route path="/quality/settings" element={<QualitySettingsPage />} />
              <Route
                path="/security"
                element={
                  <ProtectedRoute allowedRoles={['ADMIN']}>
                    <SecurityMonitoringPage />
                  </ProtectedRoute>
                }
              />
              <Route path="/profile" element={<ProfilePage />} />
              <Route path="/settings" element={<SettingsPage />} />
            </Route>

            <Route path="*" element={<Navigate to="/dashboard" replace />} />
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </ToastProvider>
  );
}
