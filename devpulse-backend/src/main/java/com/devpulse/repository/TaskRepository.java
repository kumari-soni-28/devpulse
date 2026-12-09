package com.devpulse.repository;

import com.devpulse.entity.Task;
import com.devpulse.entity.enums.TaskStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {
    @Override
    @EntityGraph(attributePaths = {"project", "issue", "createdBy", "assignee"})
    Page<Task> findAll(@Nullable Specification<Task> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"project", "issue", "createdBy", "assignee"})
    Page<Task> findByDueDateBeforeAndStatusNot(LocalDate date, TaskStatus status, Pageable pageable);
    @EntityGraph(attributePaths = {"project", "issue", "createdBy", "assignee", "sprint"})
    Page<Task> findByProjectIdInAndDueDateBeforeAndStatusNot(List<Long> projectIds, LocalDate date, TaskStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"project", "project.owner", "assignee"})
    @Query("SELECT t FROM Task t WHERE t.dueDate < :today AND t.status <> com.devpulse.entity.enums.TaskStatus.DONE")
    List<Task> findOverdueTasksWithProject(@Param("today") LocalDate today);

    @EntityGraph(attributePaths = {"project", "assignee", "sprint", "issue", "createdBy"})
    @Query("SELECT t FROM Task t WHERE t.project.id IN :projectIds")
    List<Task> findAllByProjectIdInWithRelations(@Param("projectIds") List<Long> projectIds);

    @EntityGraph(attributePaths = {"project", "assignee", "sprint", "issue", "createdBy"})
    @Query("SELECT t FROM Task t")
    List<Task> findAllWithRelations();

    @EntityGraph(attributePaths = {"project", "assignee", "sprint", "issue", "createdBy"})
    List<Task> findBySprintIdOrderByCreatedAtDesc(Long sprintId);

    @EntityGraph(attributePaths = {"project", "assignee", "sprint", "issue", "createdBy"})
    List<Task> findByProjectIdAndSprintIsNullOrderByCreatedAtDesc(Long projectId);

    long countByProjectIdAndStatusAndCompletedAtBetween(Long projectId, TaskStatus status, Instant start, Instant end);
    long countByProjectIdAndDueDateBeforeAndStatusNot(Long projectId, LocalDate date, TaskStatus status);
    List<Task> findByProjectId(Long projectId);

    @Query("SELECT t.status, COUNT(t) FROM Task t WHERE (:projectId IS NULL OR t.project.id = :projectId) GROUP BY t.status")
    List<Object[]> countGroupedByStatus(@Param("projectId") Long projectId);

    @Query("SELECT COUNT(t) FROM Task t WHERE t.dueDate < :today AND t.status <> com.devpulse.entity.enums.TaskStatus.DONE " +
           "AND (:projectId IS NULL OR t.project.id = :projectId)")
    long countOverdue(@Param("projectId") Long projectId, @Param("today") LocalDate today);

    @Query("SELECT t.assignee.id, COUNT(t) FROM Task t WHERE t.assignee IS NOT NULL AND (:projectId IS NULL OR t.project.id = :projectId) GROUP BY t.assignee.id")
    List<Object[]> countAssignedGroupedByDeveloper(@Param("projectId") Long projectId);

    @Query("SELECT t.assignee.id, t.dueDate, t.completedAt FROM Task t WHERE t.assignee IS NOT NULL " +
           "AND t.status = com.devpulse.entity.enums.TaskStatus.DONE AND t.completedAt >= :cutoff " +
           "AND (:projectId IS NULL OR t.project.id = :projectId)")
    List<Object[]> findCompletedTaskProjectionsSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);

    @Query("SELECT t.completedAt FROM Task t WHERE t.status = com.devpulse.entity.enums.TaskStatus.DONE " +
           "AND t.completedAt >= :cutoff AND (:projectId IS NULL OR t.project.id = :projectId)")
    List<Instant> findCompletedTaskDatesSince(@Param("projectId") Long projectId, @Param("cutoff") Instant cutoff);
}
