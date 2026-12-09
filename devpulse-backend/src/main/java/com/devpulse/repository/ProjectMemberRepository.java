package com.devpulse.repository;

import com.devpulse.entity.ProjectMember;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, Long> {
    @EntityGraph(attributePaths = {"project", "user"})
    Page<ProjectMember> findByProjectId(Long projectId, Pageable pageable);
    @EntityGraph(attributePaths = {"project", "user"})
    List<ProjectMember> findByUserIdIn(Collection<Long> userIds);

    @EntityGraph(attributePaths = {"project", "user", "user.roles"})
    List<ProjectMember> findByProjectIdIn(Collection<Long> projectIds);

    @EntityGraph(attributePaths = {"project", "user", "user.roles"})
    @Query("SELECT pm FROM ProjectMember pm")
    List<ProjectMember> findAllWithProjectAndUser();

    Optional<ProjectMember> findByProjectIdAndUserId(Long projectId, Long userId);
    boolean existsByProjectIdAndUserId(Long projectId, Long userId);
    void deleteByProjectIdAndUserId(Long projectId, Long userId);

    @Query("SELECT DISTINCT pm.user.id FROM ProjectMember pm WHERE pm.project.id = :projectId")
    List<Long> findUserIdsByProjectId(@Param("projectId") Long projectId);

    @Query("SELECT pm.project.id FROM ProjectMember pm WHERE pm.user.id = :userId")
    List<Long> findProjectIdsByUserId(@Param("userId") Long userId);

    @Query("SELECT pm.project.id, COUNT(pm) FROM ProjectMember pm WHERE pm.project.id IN :projectIds GROUP BY pm.project.id")
    List<Object[]> countGroupedByProjectIds(@Param("projectIds") List<Long> projectIds);
}
