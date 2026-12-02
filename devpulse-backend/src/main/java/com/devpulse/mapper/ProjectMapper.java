package com.devpulse.mapper;

import com.devpulse.dto.response.ProjectMemberResponse;
import com.devpulse.dto.response.ProjectResponse;
import com.devpulse.entity.Project;
import com.devpulse.entity.ProjectMember;
import org.springframework.stereotype.Component;

@Component
public class ProjectMapper {

    public ProjectResponse toResponse(Project project) {
        int memberCount = project.getMembers() != null ? project.getMembers().size() : 0;
        int repoCount = project.getRepositories() != null ? project.getRepositories().size() : 0;
        return toResponse(project, memberCount, repoCount);
    }

    public ProjectResponse toResponse(Project project, int memberCount, int repositoryCount) {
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
            memberCount,
            repositoryCount,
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
