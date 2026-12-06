package com.devpulse.service;

import com.devpulse.dto.request.ProjectMemberRequest;
import com.devpulse.dto.request.ProjectRequest;
import com.devpulse.dto.request.UpdateMemberRoleRequest;
import com.devpulse.dto.response.ProjectMemberResponse;
import com.devpulse.dto.response.ProjectResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.ProjectStatus;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.mapper.ProjectMapper;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.ProjectRepository;
import com.devpulse.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    @Mock
    private ProjectRepository projectRepository;
    @Mock
    private ProjectMemberRepository projectMemberRepository;
    @Mock
    private UserService userService;
    @Mock
    private ActivityLogService activityLogService;

    private ProjectService projectService;
    private User manager;

    @BeforeEach
    void setUp() {
        projectService = new ProjectService(
            projectRepository, projectMemberRepository, userService, new ProjectMapper(), activityLogService
        );

        Role pmRole = new Role(RoleName.PROJECT_MANAGER, "PM");
        pmRole.setId(2L);

        manager = new User();
        manager.setId(5L);
        manager.setUsername("pm.user");
        manager.setEmail("pm@devpulse.io");
        manager.setFullName("Project Manager");
        manager.setPasswordHash("hashed");
        manager.setActive(true);
        manager.setRoles(Set.of(pmRole));

        CustomUserDetails principal = new CustomUserDetails(manager);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createProject_ShouldPersistProjectAndAddOwnerAsMember() {
        ProjectRequest request = new ProjectRequest(
            "DevPulse Core",
            "dpc",
            "Core backend services",
            ProjectStatus.ACTIVE,
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 12, 31)
        );

        when(projectRepository.existsByProjectKeyIgnoreCase("DPC")).thenReturn(false);
        when(userService.findUserOrThrow(5L)).thenReturn(manager);
        when(projectRepository.save(any(Project.class))).thenAnswer(inv -> {
            Project p = inv.getArgument(0);
            p.setId(100L);
            return p;
        });
        when(projectMemberRepository.save(any(ProjectMember.class))).thenAnswer(inv -> {
            ProjectMember m = inv.getArgument(0);
            m.setId(200L);
            return m;
        });

        ProjectResponse response = projectService.createProject(request);

        assertEquals(100L, response.id());
        assertEquals("DPC", response.projectKey());
        assertEquals(1, response.memberCount());
        verify(projectMemberRepository).save(any(ProjectMember.class));
    }

    @Test
    void createProject_ShouldThrowDuplicateResource_WhenKeyExists() {
        ProjectRequest request = new ProjectRequest("Core", "DPC", null, null, null, null);
        when(projectRepository.existsByProjectKeyIgnoreCase("DPC")).thenReturn(true);

        assertThrows(DuplicateResourceException.class, () -> projectService.createProject(request));
    }

    @Test
    void addMember_ShouldAddTeamMemberWithRole() {
        Project project = new Project();
        project.setId(100L);
        project.setProjectKey("DPC");
        project.setName("DevPulse Core");
        project.setOwner(manager);

        User dev = new User();
        dev.setId(8L);
        dev.setUsername("dev.alex");
        dev.setFullName("Alex Dev");
        dev.setEmail("alex@devpulse.io");

        when(projectRepository.findById(100L)).thenReturn(Optional.of(project));
        when(userService.findUserOrThrow(8L)).thenReturn(dev);
        when(userService.findUserOrThrow(5L)).thenReturn(manager);
        when(projectMemberRepository.existsByProjectIdAndUserId(100L, 8L)).thenReturn(false);
        when(projectMemberRepository.save(any(ProjectMember.class))).thenAnswer(inv -> {
            ProjectMember m = inv.getArgument(0);
            m.setId(201L);
            return m;
        });

        ProjectMemberResponse member = projectService.addMember(100L, new ProjectMemberRequest(8L, ProjectRole.TECH_LEAD));

        assertEquals(8L, member.userId());
        assertEquals(ProjectRole.TECH_LEAD, member.projectRole());
    }

    @Test
    void updateMemberRole_ShouldRejectDowngradingOwner() {
        Project project = new Project();
        project.setId(100L);
        project.setProjectKey("DPC");
        project.setOwner(manager);

        ProjectMember ownerMember = new ProjectMember();
        ownerMember.setId(200L);
        ownerMember.setProject(project);
        ownerMember.setUser(manager);
        ownerMember.setProjectRole(ProjectRole.OWNER);

        when(projectRepository.findById(100L)).thenReturn(Optional.of(project));
        when(projectMemberRepository.findByProjectIdAndUserId(100L, 5L)).thenReturn(Optional.of(ownerMember));

        assertThrows(BadRequestException.class,
            () -> projectService.updateMemberRole(100L, 5L, new UpdateMemberRoleRequest(ProjectRole.DEVELOPER)));
    }

    @Test
    void verifyProjectManagementAccess_ShouldDenyProjectManagerNotAssignedToProject() {
        User otherOwner = new User();
        otherOwner.setId(99L);

        Project foreignProject = new Project();
        foreignProject.setId(101L);
        foreignProject.setProjectKey("FRN");
        foreignProject.setOwner(otherOwner);

        when(projectMemberRepository.findByProjectIdAndUserId(101L, 5L)).thenReturn(Optional.empty());

        assertThrows(com.devpulse.exception.ForbiddenOperationException.class,
            () -> projectService.verifyProjectManagementAccess(foreignProject));
    }

    @Test
    void addMember_ShouldRejectDeactivatedUser() {
        Project project = new Project();
        project.setId(100L);
        project.setProjectKey("DPC");
        project.setOwner(manager);

        User inactive = new User();
        inactive.setId(44L);
        inactive.setUsername("old.dev");
        inactive.setActive(false);

        when(projectRepository.findById(100L)).thenReturn(Optional.of(project));
        when(userService.findUserOrThrow(44L)).thenReturn(inactive);

        assertThrows(BadRequestException.class,
            () -> projectService.addMember(100L, new ProjectMemberRequest(44L, ProjectRole.DEVELOPER)));
    }

    @Test
    void verifyProjectContributorAccess_ShouldBlockViewerMutations() {
        User otherOwner = new User();
        otherOwner.setId(99L);

        Project project = new Project();
        project.setId(100L);
        project.setProjectKey("DPC");
        project.setOwner(otherOwner);

        ProjectMember viewerMember = new ProjectMember();
        viewerMember.setProject(project);
        viewerMember.setUser(manager);
        viewerMember.setProjectRole(ProjectRole.VIEWER);

        when(projectMemberRepository.existsByProjectIdAndUserId(100L, 5L)).thenReturn(true);
        when(projectMemberRepository.findByProjectIdAndUserId(100L, 5L)).thenReturn(Optional.of(viewerMember));

        assertThrows(com.devpulse.exception.ForbiddenOperationException.class,
            () -> projectService.verifyProjectContributorAccess(project));
    }
}
