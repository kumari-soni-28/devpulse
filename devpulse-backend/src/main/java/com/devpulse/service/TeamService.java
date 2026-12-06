package com.devpulse.service;

import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.TeamMemberSummaryResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.UserRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.stream.Collectors;

@Service
public class TeamService {

    private final UserRepository userRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final ProjectService projectService;

    public TeamService(
            UserRepository userRepository,
            ProjectMemberRepository projectMemberRepository,
            ProjectService projectService
    ) {
        this.userRepository = userRepository;
        this.projectMemberRepository = projectMemberRepository;
        this.projectService = projectService;
    }

    @Transactional(readOnly = true)
    public PagedResponse<TeamMemberSummaryResponse> getTeamMembers(
            String search,
            RoleName role,
            Boolean active,
            Long projectId,
            boolean enforceProjectScope,
            Pageable pageable
    ) {
        Set<Long> visibleProjectIds = null;
        List<Long> filteredUserIds = null;

        if (projectId != null) {
            Project project = projectService.findProjectOrThrow(projectId);
            if (enforceProjectScope) {
                projectService.verifyProjectMemberAccess(project);
            }
            visibleProjectIds = Set.of(projectId);
            filteredUserIds = projectMemberRepository.findUserIdsByProjectId(projectId);
            if (filteredUserIds.isEmpty()) {
                return PagedResponse.from(Page.<User>empty(pageable), u -> null);
            }
        } else if (enforceProjectScope) {
            List<Long> accessible = projectService.getAccessibleProjectIdsForCurrentUser();
            if (accessible != null) {
                visibleProjectIds = new HashSet<>(accessible);
            }
        }

        final List<Long> requiredUserIds = filteredUserIds;
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (requiredUserIds != null) {
                predicates.add(root.get("id").in(requiredUserIds));
            }
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("username")), pattern),
                    cb.like(cb.lower(root.get("email")), pattern),
                    cb.like(cb.lower(root.get("fullName")), pattern)
                ));
            }
            if (role != null) {
                Join<User, Role> rolesJoin = root.join("roles");
                predicates.add(cb.equal(rolesJoin.get("name"), role));
                query.distinct(true);
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<User> usersPage = userRepository.findAll(spec, pageable);
        List<Long> pageUserIds = usersPage.getContent().stream().map(User::getId).toList();
        Map<Long, List<ProjectMember>> membershipsByUser = pageUserIds.isEmpty()
            ? Map.of()
            : projectMemberRepository.findByUserIdIn(pageUserIds).stream()
                .collect(Collectors.groupingBy(pm -> pm.getUser().getId()));

        final Set<Long> projectVisibilityFilter = visibleProjectIds;
        return PagedResponse.from(usersPage, user -> toSummary(
            user,
            membershipsByUser.getOrDefault(user.getId(), List.of()),
            projectVisibilityFilter
        ));
    }

    private TeamMemberSummaryResponse toSummary(
            User user,
            List<ProjectMember> rawMemberships,
            Set<Long> visibleProjectIds
    ) {
        List<TeamMemberSummaryResponse.ProjectMembershipInfo> assigned = rawMemberships.stream()
            .filter(pm -> visibleProjectIds == null || visibleProjectIds.contains(pm.getProject().getId()))
            .map(pm -> new TeamMemberSummaryResponse.ProjectMembershipInfo(
                pm.getId(),
                pm.getProject().getId(),
                pm.getProject().getProjectKey(),
                pm.getProject().getName(),
                pm.getProjectRole(),
                pm.getJoinedAt()
            ))
            .sorted(Comparator.comparing(TeamMemberSummaryResponse.ProjectMembershipInfo::projectKey))
            .toList();

        Set<RoleName> roles = user.getRoles().stream()
            .map(Role::getName)
            .collect(Collectors.toCollection(LinkedHashSet::new));

        return new TeamMemberSummaryResponse(
            user.getId(),
            user.getUsername(),
            user.getEmail(),
            user.getFullName(),
            user.getJobTitle(),
            user.getGithubUsername(),
            user.getAvatarUrl(),
            user.isActive(),
            user.isActive() ? "ACTIVE" : "INACTIVE",
            roles,
            assigned.size(),
            assigned,
            user.getCreatedAt(),
            user.getUpdatedAt()
        );
    }
}
