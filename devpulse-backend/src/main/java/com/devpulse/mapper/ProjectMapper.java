package com.devpulse.mapper;

import com.devpulse.dto.response.ProjectMemberResponse;
import com.devpulse.dto.response.ProjectResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import org.springframework.stereotype.Component;

@Component
public class ProjectMapper {

    public ProjectResponse toResponse(Project project) {
        return new ProjectResponse(
            project.getId(),
            project.getName(),
            project.getProjectKey(),
            project.getDescription(),
            project.getStatus(),
            project.getOwner().getId(),
            project.getOwner().getUsername(),
            project.getOwner().getFullName(),
            project.getStartDate(),
            project.getTargetEndDate(),
            project.getMembers() != null ? project.getMembers().size() : 0,
            project.getRepositories() != null ? project.getRepositories().size() : 0,
            project.getCreatedAt(),
            project.getUpdatedAt()
        );
    }

    public ProjectMemberResponse toMemberResponse(ProjectMember member) {
        return new ProjectMemberResponse(
            member.getId(),
            member.getProject().getId(),
            member.getUser().getId(),
            member.getUser().getUsername(),
            member.getUser().getFullName(),
            member.getUser().getEmail(),
            member.getProjectRole(),
            member.getJoinedAt()
        );
    }
}
