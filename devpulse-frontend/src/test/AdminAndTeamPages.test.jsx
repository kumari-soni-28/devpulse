import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { AuthProvider } from '../context/AuthContext';
import { ToastProvider } from '../context/ToastContext';
import AdminUsersPage from '../pages/AdminUsersPage';
import TeamManagementPage from '../pages/TeamManagementPage';
import AppLayout from '../components/layout/AppLayout';
import { activityApi, adminApi, githubApi, projectApi, teamApi, userApi } from '../api/services';

vi.mock('../api/services', async () => {
  const actual = await vi.importActual('../api/services');
  return {
    ...actual,
    userApi: { getMe: vi.fn() },
    githubApi: { getStatus: vi.fn() },
    adminApi: {
      listUsers: vi.fn(),
      updateUserRole: vi.fn(),
      updateUserStatus: vi.fn(),
    },
    teamApi: {
      listMembers: vi.fn(),
    },
    projectApi: {
      list: vi.fn(),
      addMember: vi.fn(),
      removeMember: vi.fn(),
    },
    activityApi: {
      list: vi.fn(),
    },
  };
});

function setupAuthUser(roles, id = 1) {
  const user = {
    id,
    username: roles.includes('ADMIN') ? 'admin.user' : 'dev.user',
    fullName: roles.includes('ADMIN') ? 'Admin User' : 'Dev User',
    email: roles.includes('ADMIN') ? 'admin@devpulse.io' : 'dev@devpulse.io',
    roles,
  };
  localStorage.setItem('devpulse_token', 'valid-jwt');
  localStorage.setItem('devpulse_user', JSON.stringify(user));
  userApi.getMe.mockResolvedValue(user);
  return user;
}

describe('Admin User Management, Team Management, and RBAC Navigation', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
    githubApi.getStatus.mockResolvedValue({ connected: false });
  });

  it('renders AdminUsersPage, filters users, updates role and activation status with confirmation, and views audit logs', async () => {
    const user = userEvent.setup();
    setupAuthUser(['ADMIN'], 1);

    adminApi.listUsers.mockResolvedValue({
      content: [
        {
          userId: 1,
          username: 'admin.user',
          email: 'admin@devpulse.io',
          fullName: 'Admin User',
          active: true,
          membershipStatus: 'ACTIVE',
          roles: ['ADMIN'],
          assignedProjects: [{ projectId: 10, projectKey: 'DPC', projectName: 'DevPulse Core', projectRole: 'OWNER' }],
        },
        {
          userId: 2,
          username: 'maya.dev',
          email: 'maya@devpulse.io',
          fullName: 'Maya Lin',
          active: true,
          membershipStatus: 'ACTIVE',
          roles: ['DEVELOPER'],
          assignedProjects: [{ projectId: 10, projectKey: 'DPC', projectName: 'DevPulse Core', projectRole: 'DEVELOPER' }],
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 2,
    });
    adminApi.updateUserRole.mockResolvedValue({ id: 2, roles: ['PROJECT_MANAGER'] });
    adminApi.updateUserStatus.mockResolvedValue({ id: 2, active: false });
    activityApi.list.mockResolvedValue({
      content: [
        {
          id: 99,
          action: 'ROLES_UPDATED',
          entityType: 'USER',
          description: 'Updated roles for maya.dev',
          username: 'admin.user',
          createdAt: new Date().toISOString(),
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <AdminUsersPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Maya Lin')).toBeInTheDocument();
      expect(screen.getAllByText('DPC').length).toBeGreaterThanOrEqual(1);
    });

    // Search and role filtering
    await user.type(screen.getByPlaceholderText(/search users by name, username, or email/i), 'maya');
    await waitFor(() => {
      expect(adminApi.listUsers).toHaveBeenCalledWith(expect.objectContaining({ search: 'maya' }));
    });

    // Change role with confirmation dialog
    const roleSelect = screen.getByLabelText('Assign role for Maya Lin');
    await user.selectOptions(roleSelect, 'PROJECT_MANAGER');
    expect(screen.getByText('Confirm Role Change')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^confirm$/i }));

    await waitFor(() => {
      expect(adminApi.updateUserRole).toHaveBeenCalledWith(2, { role: 'PROJECT_MANAGER' });
    });

    // Deactivate user with confirmation dialog
    const deactivateButtons = screen.getAllByRole('button', { name: /deactivate/i });
    const mayaDeactivateBtn = deactivateButtons.find((btn) => !btn.disabled);
    await user.click(mayaDeactivateBtn);
    expect(screen.getByText('Confirm Account Status Change')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /^confirm$/i }));

    await waitFor(() => {
      expect(adminApi.updateUserStatus).toHaveBeenCalledWith(2, false);
    });

    // Switch to Security Audit Logs tab
    await user.click(screen.getByRole('button', { name: /security audit logs/i }));
    await waitFor(() => {
      expect(screen.getByText('Updated roles for maya.dev')).toBeInTheDocument();
    });
  });

  it('displays error banner and empty state cleanly in AdminUsersPage', async () => {
    setupAuthUser(['ADMIN'], 1);
    adminApi.listUsers.mockRejectedValueOnce({ response: { data: { message: 'Forbidden audit failure' } } });

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <AdminUsersPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Forbidden audit failure')).toBeInTheDocument();
    });

    adminApi.listUsers.mockResolvedValueOnce({ content: [], page: 0, totalPages: 0, totalElements: 0 });
    await userEvent.setup().click(screen.getByRole('button', { name: /retry/i }));
    await waitFor(() => {
      expect(screen.getByText('No users found')).toBeInTheDocument();
    });
  });

  it('renders TeamManagementPage, supports filtering, adds and removes members for PROJECT_MANAGER', async () => {
    const user = userEvent.setup();
    setupAuthUser(['PROJECT_MANAGER'], 5);

    projectApi.list.mockResolvedValue({
      content: [{ id: 10, projectKey: 'DPC', name: 'DevPulse Core' }],
    });
    teamApi.listMembers.mockResolvedValue({
      content: [
        {
          userId: 8,
          username: 'alex.dev',
          email: 'alex@devpulse.io',
          fullName: 'Alex Rivera',
          jobTitle: 'Backend Engineer',
          active: true,
          membershipStatus: 'ACTIVE',
          roles: ['DEVELOPER'],
          assignedProjects: [
            { membershipId: 50, projectId: 10, projectKey: 'DPC', projectName: 'DevPulse Core', projectRole: 'DEVELOPER' },
          ],
        },
      ],
      page: 0,
      totalPages: 1,
      totalElements: 1,
    });
    projectApi.addMember.mockResolvedValue({ id: 51, projectId: 10, userId: 8, projectRole: 'TECH_LEAD' });
    projectApi.removeMember.mockResolvedValue({});

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <TeamManagementPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Alex Rivera')).toBeInTheDocument();
      expect(screen.getByText('alex@devpulse.io')).toBeInTheDocument();
    });

    // Add Member modal workflow
    await user.click(screen.getByRole('button', { name: /add member to project/i }));
    await waitFor(() => {
      expect(screen.getByLabelText('Select project')).toBeInTheDocument();
    });
    await user.selectOptions(screen.getByLabelText('Select project role'), 'TECH_LEAD');
    await user.click(screen.getByRole('button', { name: /^add member$/i }));

    await waitFor(() => {
      expect(projectApi.addMember).toHaveBeenCalledWith('10', { userId: 8, projectRole: 'TECH_LEAD' });
    });

    // Remove Member confirmation workflow
    await user.click(screen.getByRole('button', { name: 'Remove Alex Rivera from DPC' }));
    expect(screen.getByText('Confirm Member Removal')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /confirm remove/i }));

    await waitFor(() => {
      expect(projectApi.removeMember).toHaveBeenCalledWith(10, 8);
    });
  });

  it('hides management controls for DEVELOPER on TeamManagementPage and hides User Management link in AppLayout', async () => {
    setupAuthUser(['DEVELOPER'], 9);
    projectApi.list.mockResolvedValue({ content: [] });
    teamApi.listMembers.mockResolvedValue({ content: [], page: 0, totalPages: 0, totalElements: 0 });

    const { unmount } = render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <TeamManagementPage />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('No team members found')).toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: /add member to project/i })).not.toBeInTheDocument();
    unmount();

    render(
      <ToastProvider>
        <AuthProvider>
          <MemoryRouter>
            <AppLayout />
          </MemoryRouter>
        </AuthProvider>
      </ToastProvider>
    );

    await waitFor(() => {
      expect(screen.getByText('Team Management')).toBeInTheDocument();
    });
    expect(screen.queryByText('User Management')).not.toBeInTheDocument();
  });
});
