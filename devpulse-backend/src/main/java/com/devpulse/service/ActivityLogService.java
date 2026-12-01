package com.devpulse.service;

import com.devpulse.dto.response.ActivityLogResponse;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.entity.ActivityLog;
import com.devpulse.entity.Project;
import com.devpulse.entity.User;
import com.devpulse.mapper.ActivityAndReportMapper;
import com.devpulse.repository.ActivityLogRepository;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;

@Service
public class ActivityLogService {

    private final ActivityLogRepository activityLogRepository;
    private final ActivityAndReportMapper mapper;

    public ActivityLogService(ActivityLogRepository activityLogRepository, ActivityAndReportMapper mapper) {
        this.activityLogRepository = activityLogRepository;
        this.mapper = mapper;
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
        log.setDescription(description);
        log.setMetadataJson(metadataJson);
        activityLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public PagedResponse<ActivityLogResponse> getActivityLogs(
            Long projectId,
            Long userId,
            String entityType,
            String action,
            Pageable pageable
    ) {
        Specification<ActivityLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (projectId != null) {
                predicates.add(cb.equal(root.get("project").get("id"), projectId));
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
}
