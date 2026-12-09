package com.devpulse.service;

import com.devpulse.dto.request.ProjectMemberRequest;
import com.devpulse.dto.request.ProjectRequest;
import com.devpulse.dto.request.UpdateMemberRoleRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.ProjectMemberResponse;
import com.devpulse.dto.response.ProjectResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.NotificationType;
import com.devpulse.entity.enums.ProjectRole;
import com.devpulse.entity.enums.ProjectStatus;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ForbiddenOperationException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.ProjectMapper;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.ProjectRepository;
import com.devpulse.repository.RepositoryEntityRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

@Service
public class ProjectService {

    private static final EnumSet<ProjectRole> MANAGER_PROJECT_ROLES = EnumSet.of(
        ProjectRole.OWNER, ProjectRole.PROJECT_MANAGER, ProjectRole.TECH_LEAD
    );

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final RepositoryEntityRepository repositoryEntityRepository;
    private final UserService userService;
    private final ProjectMapper projectMapper;
    private final ActivityLogService activityLogService;
    private final NotificationService notificationService;

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            UserService userService,
            ProjectMapper projectMapper,
            ActivityLogService activityLogService
    ) {
        this(projectRepository, projectMemberRepository, null, userService, projectMapper, activityLogService, null);
    }

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            UserService userService,
            ProjectMapper projectMapper,
            ActivityLogService activityLogService
    ) {
        this(projectRepository, projectMemberRepository, repositoryEntityRepository, userService, projectMapper, activityLogService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectService(
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            RepositoryEntityRepository repositoryEntityRepository,
            UserService userService,
            ProjectMapper projectMapper,
            ActivityLogService activityLogService,
            NotificationService notificationService
    ) {
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.repositoryEntityRepository = repositoryEntityRepository;
        this.userService = userService;
        this.projectMapper = projectMapper;
        this.activityLogService = activityLogService;
        this.notificationService = notificationService;
    }

    @Transactional
    public ProjectResponse createProject(ProjectRequest request) {
        String key = request.projectKey().trim().toUpperCase();
        if (projectRepository.existsByProjectKeyIgnoreCase(key)) {
            throw new DuplicateResourceException("Project with key '" + key + "' already exists");
        }
        validateDates(request);

        User owner = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());

        Project project = new Project();
        project.setName(request.name().trim());
        project.setProjectKey(key);
        project.setDescription(request.description());
        project.setStatus(request.status() != null ? request.status() : ProjectStatus.PLANNING);
        project.setOwner(owner);
        project.setStartDate(request.startDate());
        project.setTargetEndDate(request.targetEndDate());

        Project saved = projectRepository.save(project);

        ProjectMember ownerMember = new ProjectMember();
        ownerMember.setProject(saved);
        ownerMember.setUser(owner);
        ownerMember.setProjectRole(ProjectRole.OWNER);
        ownerMember.setJoinedAt(Instant.now());
        projectMemberRepository.save(ownerMember);
        saved.getMembers().add(ownerMember);

        activityLogService.record(saved, owner, "PROJECT", saved.getId(), "PROJECT_CREATED",
            "Created project '" + saved.getName() + "' (" + saved.getProjectKey() + ")", null);

        return projectMapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProjectResponse> getProjects(
            ProjectStatus status,
            Long ownerId,
            String search,
            Pageable pageable
    ) {
        List<Long> accessibleIds = getAccessibleProjectIdsForCurrentUser();
        if (accessibleIds != null && accessibleIds.isEmpty()) {
            return PagedResponse.from(Page.<Project>empty(pageable), projectMapper::toResponse);
        }
        Specification<Project> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (accessibleIds != null) {
                predicates.add(root.get("id").in(accessibleIds));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (ownerId != null) {
                predicates.add(cb.equal(root.get("owner").get("id"), ownerId));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("name")), pattern),
                    cb.like(cb.lower(root.get("projectKey")), pattern),
                    cb.like(cb.lower(root.get("description")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<Project> page = projectRepository.findAll(spec, pageable);
        List<Long> projectIds = page.getContent().stream().map(Project::getId).toList();
        if (projectIds.isEmpty() || repositoryEntityRepository == null) {
            return PagedResponse.from(page, projectMapper::toResponse);
        }
        java.util.Map<Long, Integer> memberCounts = new java.util.HashMap<>();
        for (Object[] row : projectMemberRepository.countGroupedByProjectIds(projectIds)) {
            memberCounts.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
        }
        java.util.Map<Long, Integer> repoCounts = new java.util.HashMap<>();
        for (Object[] row : repositoryEntityRepository.countGroupedByProjectIds(projectIds)) {
            repoCounts.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
        }
        return PagedResponse.from(page, p -> projectMapper.toResponse(
            p,
            memberCounts.getOrDefault(p.getId(), 0),
            repoCounts.getOrDefault(p.getId(), 0)
        ));
    }

    @Transactional(readOnly = true)
    public ProjectResponse getProjectById(Long id) {
        Project project = findProjectOrThrow(id);
        verifyProjectMemberAccess(project);
        return projectMapper.toResponse(project);
    }

    @Transactional
    public ProjectResponse updateProject(Long id, ProjectRequest request) {
        Project project = findProjectOrThrow(id);
        verifyProjectManagementAccess(project);
        validateDates(request);

        String newKey = request.projectKey().trim().toUpperCase();
        if (!project.getProjectKey().equalsIgnoreCase(newKey)
                && projectRepository.existsByProjectKeyIgnoreCase(newKey)) {
            throw new DuplicateResourceException("Project with key '" + newKey + "' already exists");
        }

        project.setName(request.name().trim());
        project.setProjectKey(newKey);
        project.setDescription(request.description());
        if (request.status() != null) {
            project.setStatus(request.status());
        }
        project.setStartDate(request.startDate());
        project.setTargetEndDate(request.targetEndDate());

        Project updated = projectRepository.save(project);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(updated, actor, "PROJECT", updated.getId(), "PROJECT_UPDATED",
            "Updated project '" + updated.getName() + "'", null);
        if (notificationService != null) {
            notificationService.notifyProjectUpdate(
                updated,
                actor,
                NotificationType.PROJECT_UPDATE,
                "Project updated: " + updated.getProjectKey(),
                actor.getUsername() + " updated project '" + updated.getName() + "' (status: " + updated.getStatus() + ").",
                "PROJECT",
                updated.getId(),
                "/projects/" + updated.getId(),
                null
            );
        }

        return projectMapper.toResponse(updated);
    }

    @Transactional
    public void deleteProject(Long id) {
        Project project = findProjectOrThrow(id);
        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isAdmin = SecurityUtils.hasRole("ADMIN");
        if (!isAdmin && !project.getOwner().getId().equals(currentUserId)) {
            throw new ForbiddenOperationException("Only the project owner or an ADMIN can delete this project");
        }
        String name = project.getName();
        String key = project.getProjectKey();
        User actor = userService.findUserOrThrow(currentUserId);
        projectRepository.delete(project);
        activityLogService.record(null, actor, "PROJECT", id, "PROJECT_DELETED",
            "Deleted project '" + name + "' (" + key + ")", null);
    }

    @Transactional
    public ProjectMemberResponse addMember(Long projectId, ProjectMemberRequest request) {
        Project project = findProjectOrThrow(projectId);
        verifyProjectManagementAccess(project);

        User targetUser = userService.findUserOrThrow(request.userId());
        if (!targetUser.isActive()) {
            throw new BadRequestException("Cannot add deactivated user '" + targetUser.getUsername() + "' to a project");
        }
        if (projectMemberRepository.existsByProjectIdAndUserId(projectId, targetUser.getId())) {
            throw new DuplicateResourceException("User is already a member of project " + project.getProjectKey());
        }

        ProjectMember member = new ProjectMember();
        member.setProject(project);
        member.setUser(targetUser);
        member.setProjectRole(request.projectRole());
        member.setJoinedAt(Instant.now());

        ProjectMember saved = projectMemberRepository.save(member);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "PROJECT_MEMBER", saved.getId(), "MEMBER_ADDED",
            "Added " + targetUser.getUsername() + " as " + request.projectRole() + " to project " + project.getProjectKey(),
            "{\"targetUserId\":" + targetUser.getId() + ",\"projectRole\":\"" + request.projectRole().name() + "\"}");
        if (notificationService != null) {
            notificationService.notifyProjectUpdate(
                project,
                actor,
                NotificationType.PROJECT_UPDATE,
                "Added to project " + project.getProjectKey(),
                actor.getUsername() + " added you as " + request.projectRole() + " to project '" + project.getName() + "'.",
                "PROJECT",
                project.getId(),
                "/projects/" + project.getId(),
                List.of(targetUser)
            );
        }

        return projectMapper.toMemberResponse(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ProjectMemberResponse> getMembers(Long projectId, Pageable pageable) {
        Project project = findProjectOrThrow(projectId);
        verifyProjectMemberAccess(project);
        Page<ProjectMember> page = projectMemberRepository.findByProjectId(projectId, pageable);
        return PagedResponse.from(page, projectMapper::toMemberResponse);
    }

    @Transactional
    public ProjectMemberResponse updateMemberRole(Long projectId, Long userId, UpdateMemberRoleRequest request) {
        Project project = findProjectOrThrow(projectId);
        verifyProjectManagementAccess(project);

        ProjectMember member = projectMemberRepository.findByProjectIdAndUserId(projectId, userId)
            .orElseThrow(() -> new ResourceNotFoundException("Project member not found for user id: " + userId));

        if (project.getOwner().getId().equals(userId) && request.projectRole() != ProjectRole.OWNER) {
            throw new BadRequestException("Project owner role cannot be downgraded");
        }

        member.setProjectRole(request.projectRole());
        ProjectMember updated = projectMemberRepository.save(member);

        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "PROJECT_MEMBER", updated.getId(), "MEMBER_ROLE_UPDATED",
            "Updated role for user " + updated.getUser().getUsername() + " to " + request.projectRole(), null);

        return projectMapper.toMemberResponse(updated);
    }

    @Transactional
    public void removeMember(Long projectId, Long userId) {
        Project project = findProjectOrThrow(projectId);
        verifyProjectManagementAccess(project);

        if (project.getOwner().getId().equals(userId)) {
            throw new BadRequestException("Cannot remove the project owner from the project");
        }

        ProjectMember member = projectMemberRepository.findByProjectIdAndUserId(projectId, userId)
            .orElseThrow(() -> new ResourceNotFoundException("Project member not found for user id: " + userId));

        projectMemberRepository.delete(member);
        User actor = userService.findUserOrThrow(SecurityUtils.getCurrentUserId());
        activityLogService.record(project, actor, "PROJECT_MEMBER", member.getId(), "MEMBER_REMOVED",
            "Removed user " + member.getUser().getUsername() + " from project " + project.getProjectKey(), null);
    }

    public Project findProjectOrThrow(Long id) {
        return projectRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("Project not found with id: " + id));
    }

    public void verifyProjectManagementAccess(Project project) {
        if (SecurityUtils.hasRole("ADMIN")) {
            return;
        }
        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isOwner = project.getOwner() != null && project.getOwner().getId().equals(currentUserId);
        if (isOwner) {
            return;
        }
        if (SecurityUtils.hasRole("PROJECT_MANAGER")) {
            ProjectMember membership = projectMemberRepository.findByProjectIdAndUserId(project.getId(), currentUserId)
                .orElse(null);
            if (membership != null && MANAGER_PROJECT_ROLES.contains(membership.getProjectRole())) {
                return;
            }
        }
        throw new ForbiddenOperationException("Insufficient permissions to manage project " + project.getProjectKey());
    }

    public void verifyProjectMemberAccess(Project project) {
        if (SecurityUtils.hasRole("ADMIN")) {
            return;
        }
        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isOwner = project.getOwner() != null && project.getOwner().getId().equals(currentUserId);
        if (isOwner || projectMemberRepository.existsByProjectIdAndUserId(project.getId(), currentUserId)) {
            return;
        }
        throw new ForbiddenOperationException("You do not have membership access to project " + project.getProjectKey());
    }

    public void verifyProjectContributorAccess(Project project) {
        verifyProjectMemberAccess(project);
        if (SecurityUtils.hasRole("ADMIN")) {
            return;
        }
        Long currentUserId = SecurityUtils.getCurrentUserId();
        boolean isOwner = project.getOwner() != null && project.getOwner().getId().equals(currentUserId);
        if (isOwner) {
            return;
        }
        ProjectMember member = projectMemberRepository.findByProjectIdAndUserId(project.getId(), currentUserId)
            .orElse(null);
        if (member != null && member.getProjectRole() == ProjectRole.VIEWER) {
            throw new ForbiddenOperationException("Viewers have read-only access to project " + project.getProjectKey());
        }
    }

    public List<Long> getAccessibleProjectIdsForCurrentUser() {
        if (SecurityUtils.hasRole("ADMIN")) {
            return null;
        }
        Long currentUserId = SecurityUtils.getCurrentUserId();
        java.util.LinkedHashSet<Long> ids = new java.util.LinkedHashSet<>();
        ids.addAll(projectMemberRepository.findProjectIdsByUserId(currentUserId));
        ids.addAll(projectRepository.findProjectIdsByOwnerId(currentUserId));
        return new ArrayList<>(ids);
    }

    private void validateDates(ProjectRequest request) {
        if (request.startDate() != null && request.targetEndDate() != null
                && request.targetEndDate().isBefore(request.startDate())) {
            throw new BadRequestException("Target end date cannot be before start date");
        }
    }
}
