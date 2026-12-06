package com.devpulse.service;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.entity.ActivityLog;
import com.devpulse.entity.Project;
import com.devpulse.entity.User;
import com.devpulse.exception.ForbiddenOperationException;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.ActivityLogRepository;
import com.devpulse.repository.ProjectMemberRepository;
import com.devpulse.repository.ProjectRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
public class ActivityLogService {

    private final ActivityLogRepository activityLogRepository;
    private final ActivityAndReportMapper mapper;
    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final TransactionTemplate requiresNewTx;

    public ActivityLogService(ActivityLogRepository activityLogRepository, ActivityAndReportMapper mapper) {
        this(activityLogRepository, mapper, null, null, null, null);
    }

    @Autowired
    public ActivityLogService(
            ActivityLogRepository activityLogRepository,
            ActivityAndReportMapper mapper,
            UserRepository userRepository,
            ProjectRepository projectRepository,
            ProjectMemberRepository projectMemberRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.activityLogRepository = activityLogRepository;
        this.mapper = mapper;
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.projectMemberRepository = projectMemberRepository;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
    }

    @Transactional
    public void record(
            Project project,
            User user,
            String entityType,
            Long entityId,
            String action,
            String description,
            String metadataJson
    ) {
        ActivityLog log = new ActivityLog();
        log.setProject(project);
        log.setUser(user);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setAction(action);
        log.setDescription(truncate(description, 490));
        log.setMetadataJson(metadataJson);
        activityLogRepository.save(log);
    }

    /**
     * Persists security and unauthorized-access audit records in an isolated REQUIRES_NEW
     * transaction so they remain committed even if the rejected business transaction rolls back.
     */
    public void recordSecurityEvent(
            Long projectId,
            Long actorUserId,
            String entityType,
            Long entityId,
            String action,
            String description,
            String metadataJson
    ) {
        Runnable saveAction = () -> {
            Project project = (projectId != null && projectRepository != null)
                ? projectRepository.findById(projectId).orElse(null) : null;
            User actor = (actorUserId != null && userRepository != null)
                ? userRepository.findById(actorUserId).orElse(null) : null;
            record(project, actor, entityType, entityId, action, description, metadataJson);
        };
        if (requiresNewTx != null) {
            requiresNewTx.executeWithoutResult(status -> saveAction.run());
        } else {
            saveAction.run();
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<ActivityLogResponse> getActivityLogs(
            Long projectId,
            Long userId,
            String entityType,
            String action,
            Pageable pageable
    ) {
        boolean isAdmin = SecurityUtils.hasRole("ADMIN");
        List<Long> scopedProjectIds = null;
        if (!isAdmin) {
            Long currentUserId = SecurityUtils.getCurrentUserId();
            if (projectId != null && projectRepository != null && projectMemberRepository != null) {
                Project project = projectRepository.findById(projectId).orElse(null);
                boolean isOwner = project != null && project.getOwner() != null && project.getOwner().getId().equals(currentUserId);
                boolean isMember = project != null && projectMemberRepository.existsByProjectIdAndUserId(projectId, currentUserId);
                if (!isOwner && !isMember) {
                    throw new ForbiddenOperationException("You do not have permission to view audit logs for project " + projectId);
                }
            } else if (projectRepository != null && projectMemberRepository != null) {
                Set<Long> accessible = new LinkedHashSet<>();
                accessible.addAll(projectMemberRepository.findProjectIdsByUserId(currentUserId));
                accessible.addAll(projectRepository.findProjectIdsByOwnerId(currentUserId));
                scopedProjectIds = new ArrayList<>(accessible);
                if (scopedProjectIds.isEmpty()) {
                    return PagedResponse.from(Page.empty(pageable), mapper::toActivityResponse);
                }
            }
        }

        final List<Long> allowedProjectIds = scopedProjectIds;
        Specification<ActivityLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
            } else if (allowedProjectIds != null) {
                predicates.add(root.get("project").get("id").in(allowedProjectIds));
            }
            if (userId != null) {
                predicates.add(cb.equal(root.get("user").get("id"), userId));
            }
            if (StringUtils.hasText(entityType)) {
                predicates.add(cb.equal(cb.upper(root.get("entityType")), entityType.trim().toUpperCase()));
            }
            if (StringUtils.hasText(action)) {
                predicates.add(cb.equal(cb.upper(root.get("action")), action.trim().toUpperCase()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<ActivityLog> page = activityLogRepository.findAll(spec, pageable);
        return PagedResponse.from(page, mapper::toActivityResponse);
    }

    @Transactional(readOnly = true)
    public List<ActivityLogResponse> getEntityHistory(String entityType, Long entityId) {
        return activityLogRepository.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(entityType, entityId).stream()
            .map(mapper::toActivityResponse)
            .toList();
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return "";
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
